package com.sbn.packaging;

import static com.sbn.packaging.PackagingSupport.currentStaff;

import com.sbn.inventory.InventoryTraceQuery;
import com.sbn.item.ItemQuery;
import com.sbn.platform.audit.AuditService;
import com.sbn.platform.packaging.WorkOrderHeaderPort;
import com.sbn.platform.scope.ScopeCatalog;
import com.sbn.platform.scope.ScopeGuard;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.NotFoundException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Which art is printed on a packaging lot: written by a conversion run, or by QA for supplier-printed packaging. */
@Service
@Transactional
class LotArtService {

    private static final String VIEW = "PACKAGING_VIEW";
    private static final Set<String> ONCE_APPROVED = Set.of("ACTIVE", "SUPERSEDED", "RETIRED");

    private final JdbcTemplate jdbc;
    private final InventoryTraceQuery inventory;
    private final ItemQuery items;
    private final LotPlantResolver resolver;
    private final PlantProfileService plants;
    private final ScopeCatalog catalog;
    private final ScopeGuard scope;
    private final AuditService audit;
    private final WorkOrderHeaderPort workOrders;

    LotArtService(JdbcTemplate jdbc, InventoryTraceQuery inventory, ItemQuery items, LotPlantResolver resolver,
                  PlantProfileService plants, ScopeCatalog catalog, ScopeGuard scope, AuditService audit, WorkOrderHeaderPort workOrders) {
        this.jdbc = jdbc;
        this.inventory = inventory;
        this.items = items;
        this.resolver = resolver;
        this.plants = plants;
        this.catalog = catalog;
        this.scope = scope;
        this.audit = audit;
        this.workOrders = workOrders;
    }

    /** A lot and, for printed packaging, the factory that decides who may see it. */
    private record Target(UUID itemId, boolean packaging, UUID factoryId) { }

    private Target target(UUID lotId) {
        InventoryTraceQuery.LotHeader lot = inventory.findLotHeader(lotId).orElseThrow(() -> new NotFoundException("Lot not found"));
        boolean packaging = items.find(lot.itemId()).map(i -> "PACKAGING".equals(i.kind())).orElse(false);
        if (!packaging) return new Target(lot.itemId(), false, null);
        // A lot made here belongs to its work order's plant, even when nothing was issued to that order yet.
        Set<UUID> producers = workOrders.producingFactories(lotId);
        UUID factory = producers.size() == 1 ? producers.iterator().next()
                : resolver.resolve(lotId, "PRODUCTION".equals(lot.origin()), catalog.allFactories());
        if (!scope.can(VIEW, factory)) throw new NotFoundException("Lot not found");
        return new Target(lot.itemId(), true, factory);
    }

    @Transactional(readOnly = true)
    LotArtView view(UUID lotId) {
        Target target = target(lotId);
        if (!target.packaging()) return new LotArtView(false, null, List.of());
        List<ArtChoice> choices = jdbc.query("""
                select v.id, v.spec_id, s.market, v.version_no, v.status from packaging.spec_version v
                  join packaging.spec s on s.id = v.spec_id
                 where s.packaging_item_id = ? and v.status in ('ACTIVE', 'SUPERSEDED', 'RETIRED')
                 order by s.market, v.version_no desc""",
                (rs, n) -> new ArtChoice(rs.getObject("id", UUID.class), rs.getObject("spec_id", UUID.class), rs.getString("market"),
                        rs.getInt("version_no"), rs.getString("status")), target.itemId());
        return new LotArtView(true, art(lotId), choices);
    }

    private LotArt art(UUID lotId) {
        return jdbc.query("""
                select v.spec_id, v.version_no, s.market, a.plant_code, a.source, a.wo_id, a.recorded_at, v.sample
                  from packaging.lot_spec a join packaging.spec_version v on v.id = a.spec_version_id
                  join packaging.spec s on s.id = v.spec_id where a.lot_id = ?""",
                (rs, n) -> new LotArt(rs.getObject("spec_id", UUID.class), rs.getInt("version_no"), rs.getString("market"), rs.getString("plant_code"),
                        rs.getString("source"), rs.getObject("wo_id", UUID.class), rs.getObject("recorded_at", Timestamp.class) == null ? null
                                : rs.getTimestamp("recorded_at").toInstant(), rs.getBoolean("sample")), lotId).stream().findFirst().orElse(null);
    }

    LotArtView record(UUID lotId, RecordArtRequest req) {
        Target target = target(lotId);
        if (!target.packaging()) throw new BusinessRuleException("LOT_ART_ITEM_MISMATCH", "Only printed packaging lots carry art");
        if (!scope.can("QA_RELEASE", target.factoryId())) throw new AccessDeniedException("Recording lot art needs QA release rights in this plant");
        record Version(UUID packagingItemId, String status) { }
        Version version = jdbc.query("""
                select s.packaging_item_id, v.status from packaging.spec_version v join packaging.spec s on s.id = v.spec_id where v.id = ?""",
                (rs, n) -> new Version(rs.getObject("packaging_item_id", UUID.class), rs.getString("status")), req.specVersionId())
                .stream().findFirst().orElseThrow(() -> new NotFoundException("Packaging spec version not found"));
        if (!target.itemId().equals(version.packagingItemId())) {
            throw new BusinessRuleException("LOT_ART_ITEM_MISMATCH", "This art belongs to another packaging item than the lot");
        }
        if (!ONCE_APPROVED.contains(version.status())) {
            throw new BusinessRuleException("PACKAGING_SPEC_NOT_APPROVED", "Only art that was approved can be on a lot");
        }
        PlantProfile profile = plants.activeFor(req.printedForFactoryId())
                .orElseThrow(() -> new BusinessRuleException("PLANT_PRINT_PROFILE_MISSING", "The plant has no approved plant print profile"));
        LotArt before = art(lotId);
        // An in-house record is what the run actually printed; only a supplier record can be corrected.
        int written = jdbc.update("""
                insert into packaging.lot_spec(lot_id, spec_version_id, plant_code, source, recorded_by) values (?, ?, ?, 'SUPPLIER', ?)
                on conflict (lot_id) do update set spec_version_id = excluded.spec_version_id, plant_code = excluded.plant_code,
                    recorded_by = excluded.recorded_by, recorded_at = now()
                 where packaging.lot_spec.source = 'SUPPLIER'""", lotId, req.specVersionId(), profile.plantCode(), currentStaff());
        if (written == 0) throw new BusinessRuleException("LOT_ART_CONFLICT", "The art of this lot was recorded by its print run and cannot be changed");
        audit.record("PACKAGING_LOT_ART_RECORDED", "lot", lotId, target.factoryId(), before, art(lotId));
        return view(lotId);
    }
}
