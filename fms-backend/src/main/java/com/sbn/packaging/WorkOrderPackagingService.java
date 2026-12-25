package com.sbn.packaging;

import com.sbn.platform.packaging.WorkOrderPackagingPort;
import com.sbn.platform.web.BusinessRuleException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Pins the approved art to a work order, and copies it onto the packaging lots the order makes. */
@Service
@Transactional
class WorkOrderPackagingService implements WorkOrderPackagingPort {

    /** One spec that concerns an item; the version fields are null when the spec has no ACTIVE version. */
    record Candidate(UUID specId, String market, UUID versionId, Integer versionNo) { }

    private final JdbcTemplate jdbc;
    private final PlantProfileService plants;

    WorkOrderPackagingService(JdbcTemplate jdbc, PlantProfileService plants) {
        this.jdbc = jdbc;
        this.plants = plants;
    }

    /** CONVERSION for printed packaging, PACKING for a finished good, null for anything else. */
    static String kindOf(String itemKind) {
        return switch (itemKind) {
            case "PACKAGING" -> "CONVERSION";
            case "FINISHED_GOOD" -> "PACKING";
            default -> null;
        };
    }

    List<Candidate> candidates(String kind, UUID itemId) {
        String column = kind.equals("CONVERSION") ? "s.packaging_item_id" : "s.item_id";
        return jdbc.query("""
                select s.id, s.market, v.id as version_id, v.version_no from packaging.spec s
                  left join packaging.spec_version v on v.spec_id = s.id and v.status = 'ACTIVE'
                 where %s = ? order by s.market""".formatted(column),
                (rs, n) -> new Candidate(rs.getObject("id", UUID.class), rs.getString("market"), rs.getObject("version_id", UUID.class),
                        (Integer) rs.getObject("version_no")), itemId);
    }

    @Override
    public void pinAtRelease(Release release) {
        String kind = kindOf(release.itemKind());
        if (kind == null) return;
        List<Candidate> all = candidates(kind, release.itemId());
        if (all.isEmpty()) return;
        List<Candidate> active = all.stream().filter(c -> c.versionId() != null).toList();
        if (active.isEmpty()) {
            // Printed packaging must not be printed from unapproved art; a finished good may be made while its spec is drafted.
            if (kind.equals("CONVERSION")) throw new BusinessRuleException("PACKAGING_SPEC_NOT_ACTIVE", "The packaging spec of this item has no approved version");
            return;
        }
        Candidate chosen = choose(active, release.market());
        if (kind.equals("PACKING") && release.printedForFactoryId() != null && !release.printedForFactoryId().equals(release.factoryId())) {
            throw new BusinessRuleException("PRINTED_FOR_NOT_ALLOWED", "A packing run always uses the pack art of its own plant");
        }
        if (!release.lotTracked()) {
            // Without a lot, printed packaging carries no art and a finished good has nothing to hold in quarantine.
            throw new BusinessRuleException("PACKAGING_ITEM_NOT_LOT_TRACKED", "An item with packaging art must be lot tracked");
        }
        UUID plant = release.printedForFactoryId() == null ? release.factoryId() : release.printedForFactoryId();
        PlantProfile profile = plants.activeFor(plant)
                .orElseThrow(() -> new BusinessRuleException("PLANT_PRINT_PROFILE_MISSING", "The plant has no approved plant print profile"));
        jdbc.update("""
                insert into packaging.wo_spec_pin(wo_id, kind, spec_id, spec_version_id, plant_factory_id, plant_code, pinned_by)
                values (?, ?, ?, ?, ?, ?, ?)""",
                release.woId(), kind, chosen.specId(), chosen.versionId(), plant, profile.plantCode(), release.releasedBy());
    }

    private static Candidate choose(List<Candidate> active, String market) {
        List<String> markets = active.stream().map(Candidate::market).toList();
        if (market == null || market.isBlank()) {
            if (active.size() == 1) return active.get(0);
            throw new BusinessRuleException("PACKAGING_MARKET_REQUIRED", "Say which market this run is for: " + String.join(", ", markets),
                    Map.of("markets", markets));
        }
        return active.stream().filter(c -> c.market().equals(market)).findFirst()
                .orElseThrow(() -> new BusinessRuleException("PACKAGING_MARKET_UNKNOWN", "No approved packaging spec for market " + market));
    }

    /**
     * A lot carries one art. A print run may add to a lot only when that lot is new or already holds the same
     * in-house art; any other run may not add to a lot that carries art.
     */
    @Override
    public void recordOutputArt(UUID woId, UUID lotId, boolean lotExisted) {
        Art pin = jdbc.query("select spec_version_id, plant_code from packaging.wo_spec_pin where wo_id = ? and kind = 'CONVERSION'",
                (rs, n) -> new Art(rs.getObject("spec_version_id", UUID.class), rs.getString("plant_code"), "CONVERSION"), woId)
                .stream().findFirst().orElse(null);
        Art held = art(lotId);
        if (pin == null) {
            if (held != null) throw lotArtConflict();
            return;
        }
        if (held == null) {
            if (lotExisted) throw lotArtConflict();
            jdbc.update("""
                    insert into packaging.lot_spec(lot_id, spec_version_id, plant_code, source, wo_id, recorded_by) values (?, ?, ?, 'CONVERSION', ?, ?)
                    on conflict (lot_id) do nothing""", lotId, pin.versionId(), pin.plantCode(), woId, PackagingSupport.currentStaff());
            held = art(lotId);
        }
        if (!pin.equals(held)) throw lotArtConflict();
    }

    private Art art(UUID lotId) {
        return jdbc.query("select spec_version_id, plant_code, source from packaging.lot_spec where lot_id = ?",
                (rs, n) -> new Art(rs.getObject("spec_version_id", UUID.class), rs.getString("plant_code"), rs.getString("source")), lotId)
                .stream().findFirst().orElse(null);
    }

    private static BusinessRuleException lotArtConflict() {
        return new BusinessRuleException("LOT_ART_CONFLICT", "This lot number is already in use for other packaging: use a new lot number");
    }

    private record Art(UUID versionId, String plantCode, String source) { }
}
