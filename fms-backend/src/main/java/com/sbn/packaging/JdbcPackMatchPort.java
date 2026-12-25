package com.sbn.packaging;

import com.sbn.inventory.InventoryTraceQuery;
import com.sbn.item.ItemQuery;
import com.sbn.platform.packaging.PackMatchPort;
import com.sbn.platform.packaging.WorkOrderHeaderPort;
import com.sbn.platform.web.BusinessRuleException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the pinned art, the art on packaging lots, and what the work orders took, for the match gate. */
@Service
@Transactional(readOnly = true)
class JdbcPackMatchPort implements PackMatchPort {

    private static final String ART = """
            select s.id as spec_id, v.id as version_id, v.version_no, v.content ->> 'brand' as brand,
                   v.content ->> 'flavor_code' as flavor_code, s.item_id, s.market, v.sample, s.packaging_item_id
              from packaging.spec s join packaging.spec_version v on v.spec_id = s.id
            """;

    private final JdbcTemplate jdbc;
    private final WorkOrderHeaderPort orders;
    private final InventoryTraceQuery lots;
    private final ItemQuery items;
    private final PlantProfileService plants;

    JdbcPackMatchPort(JdbcTemplate jdbc, WorkOrderHeaderPort orders, InventoryTraceQuery lots, ItemQuery items, PlantProfileService plants) {
        this.jdbc = jdbc;
        this.orders = orders;
        this.lots = lots;
        this.items = items;
        this.plants = plants;
    }

    @Override
    public boolean required(UUID lotId) {
        List<UUID> made = orders.producingWorkOrders(lotId);
        if (made.isEmpty()) return false;
        return made.stream().anyMatch(this::pinnedForPacking)
                || lots.findLotById(lotId).map(l -> hasActiveSpec(l.itemId())).orElse(false);
    }

    @Override
    public boolean requiredAtOutput(UUID itemId, UUID woId) {
        return pinnedForPacking(woId) || hasActiveSpec(itemId);
    }

    private boolean pinnedForPacking(UUID woId) {
        return jdbc.queryForObject("select count(*) from packaging.wo_spec_pin where wo_id = ? and kind = 'PACKING'", Integer.class, woId) > 0;
    }

    private boolean hasActiveSpec(UUID itemId) {
        return jdbc.queryForObject("""
                select count(*) from packaging.spec s join packaging.spec_version v on v.spec_id = s.id and v.status = 'ACTIVE'
                 where s.item_id = ?""", Integer.class, itemId) > 0;
    }

    /** An art with the packaging item it is printed on, which only this class needs. */
    private record Found(Art art, UUID packagingItemId) { }

    private List<Found> art(String where, String plantCode, Object... args) {
        return jdbc.query(ART + where, (rs, n) -> {
            UUID itemId = rs.getObject("item_id", UUID.class);
            return new Found(new Art(rs.getObject("spec_id", UUID.class), rs.getObject("version_id", UUID.class), rs.getInt("version_no"),
                    rs.getString("brand"), rs.getString("flavor_code"), itemId, items.find(itemId).map(i -> i.code()).orElse("?"),
                    rs.getString("market"), plantCode, rs.getBoolean("sample")), rs.getObject("packaging_item_id", UUID.class));
        }, args);
    }

    private List<Found> expected(UUID lotId, List<UUID> made) {
        Map<String, Found> out = new LinkedHashMap<>();
        for (UUID wo : made) {
            jdbc.query("select spec_version_id, plant_code from packaging.wo_spec_pin where wo_id = ? and kind = 'PACKING'", rs -> {
                UUID version = rs.getObject("spec_version_id", UUID.class);
                String plant = rs.getString("plant_code");
                art("where v.id = ?", plant, version).forEach(f -> out.put(version + plant, f));
            }, wo);
        }
        if (!out.isEmpty() || made.isEmpty()) return List.copyOf(out.values());
        // Released before the spec existed: the one approved spec of the item, or nothing to compare with.
        UUID itemId = lots.findLotById(lotId).map(InventoryTraceQuery.LotRef::itemId).orElse(null);
        String plant = orders.find(made.get(0)).flatMap(h -> plants.activeFor(h.factoryId())).map(PlantProfile::plantCode).orElse(null);
        if (itemId == null || plant == null) return List.of();
        List<Found> active = art("where s.item_id = ? and v.status = 'ACTIVE'", plant, itemId);
        return active.size() == 1 ? active : List.of();
    }

    @Override
    public Facts facts(UUID lotId, List<UUID> scannedIds, List<String> scannedNos) {
        List<UUID> made = orders.producingWorkOrders(lotId);
        List<Found> expected = expected(lotId, made);
        Set<UUID> printed = new LinkedHashSet<>();
        expected.stream().map(Found::packagingItemId).filter(Objects::nonNull).forEach(printed::add);

        Set<UUID> issued = new LinkedHashSet<>();
        made.forEach(wo -> issued.addAll(orders.netIssuedLots(wo)));

        Set<UUID> loaded = new LinkedHashSet<>();
        for (UUID id : scannedIds) {
            if (lots.findLotById(id).isEmpty()) throw unknown(id.toString());
            loaded.add(id);
        }
        // Film of another product is the likeliest wrong roll, so every item any spec prints on is looked at.
        Set<UUID> packaging = new LinkedHashSet<>(printed);
        packaging.addAll(jdbc.queryForList("select distinct packaging_item_id from packaging.spec where packaging_item_id is not null", UUID.class));
        for (String no : scannedNos) loaded.add(byNumber(no.trim(), packaging));
        // Cartons and glue are issued too; only a roll with art, or of a printed item, belongs on the line check.
        issued.stream().filter(id -> recorded(id).isPresent() || lots.findLotById(id).map(l -> packaging.contains(l.itemId())).orElse(false))
                .forEach(loaded::add);

        List<Roll> rolls = new ArrayList<>();
        for (UUID id : loaded) {
            rolls.add(new Roll(id, lots.findLotById(id).map(InventoryTraceQuery.LotRef::lotNo).orElse("?"), recorded(id).orElse(null), issued.contains(id)));
        }
        return new Facts(expected.stream().map(Found::art).toList(), rolls);
    }

    private Optional<Art> recorded(UUID lotId) {
        return jdbc.query("select spec_version_id, plant_code from packaging.lot_spec where lot_id = ?",
                (rs, n) -> Map.entry(rs.getObject("spec_version_id", UUID.class), rs.getString("plant_code")), lotId)
                .stream().findFirst()
                .flatMap(e -> art("where v.id = ?", e.getValue(), e.getKey()).stream().findFirst().map(Found::art));
    }

    private UUID byNumber(String lotNo, Set<UUID> packaging) {
        List<UUID> found = lots.findLotsByNo(lotNo).stream().filter(l -> packaging.contains(l.itemId()) || recorded(l.id()).isPresent())
                .map(InventoryTraceQuery.LotRef::id).toList();
        if (found.isEmpty()) throw unknown(lotNo);
        if (found.size() > 1) {
            throw new BusinessRuleException("PACKAGING_LOT_AMBIGUOUS", "Lot number " + lotNo + " exists on two packaging items");
        }
        return found.get(0);
    }

    private static BusinessRuleException unknown(String what) {
        return new BusinessRuleException("PACKAGING_LOT_UNKNOWN", "No packaging lot " + what);
    }

    @Override
    public long lineState(UUID lotId) {
        return orders.lineState(lotId);
    }
}
