package com.sbn.compliance;

import com.sbn.platform.compliance.LotComplianceLookup;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class LotComplianceLookupService implements LotComplianceLookup {

    private final NamedParameterJdbcTemplate jdbc;

    LotComplianceLookupService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<HoldView> holdsFor(UUID lotId, Set<UUID> visibleFactories) {
        if (lotId == null || visibleFactories == null || visibleFactories.isEmpty()) return List.of();
        return jdbc.query("""
                select lot_id, factory_id, receipt_line_id, flag_codes, status, override_reason, created_at,
                       override_requested_by is not null as override_requested
                  from compliance.lot_hold
                 where lot_id = :lot and factory_id in (:factories)
                 order by created_at desc""", new MapSqlParameterSource("lot", lotId).addValue("factories", visibleFactories),
                (rs, n) -> new HoldView(rs.getObject("lot_id", UUID.class), rs.getObject("factory_id", UUID.class),
                        rs.getObject("receipt_line_id", UUID.class),
                        Arrays.stream(rs.getString("flag_codes").split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList(),
                        rs.getString("status"), rs.getString("override_reason"), rs.getTimestamp("created_at").toInstant(),
                        rs.getBoolean("override_requested")));
    }

    @Override
    public ItemCompliance forItem(UUID itemId) {
        return jdbc.query("""
                select coalesce(c.halal_required, false) as halal_required,
                       coalesce(r.qa_release_required, false) as qa_release_required,
                       r.bpom_reg_no
                  from (select cast(:item as uuid) as item_id) i
                  left join compliance.item_compliance c on c.item_id = i.item_id
                  left join compliance.item_release_rule r on r.item_id = i.item_id""",
                new MapSqlParameterSource("item", itemId),
                (rs, n) -> new ItemCompliance(rs.getBoolean("halal_required"), rs.getBoolean("qa_release_required"), rs.getString("bpom_reg_no")))
                .stream().findFirst().orElse(new ItemCompliance(false, false, null));
    }
}
