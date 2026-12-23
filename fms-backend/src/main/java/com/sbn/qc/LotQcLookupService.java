package com.sbn.qc;

import com.sbn.platform.qc.LotQcLookup;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class LotQcLookupService implements LotQcLookup {

    private final NamedParameterJdbcTemplate jdbc;

    LotQcLookupService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<InspectionView> inspectionsFor(UUID lotId, Set<UUID> visibleFactories) {
        if (lotId == null || visibleFactories == null || visibleFactories.isEmpty()) return List.of();
        return jdbc.query("""
                select id, no, factory_id, inspection_type, status
                  from qc.inspection
                 where lot_id = :lot and factory_id in (:factories)
                 order by started_at desc, no""", new MapSqlParameterSource("lot", lotId).addValue("factories", visibleFactories),
                (rs, n) -> new InspectionView(rs.getObject("id", UUID.class), rs.getString("no"), rs.getObject("factory_id", UUID.class),
                        rs.getString("inspection_type"), rs.getString("status")));
    }

    @Override
    public List<RecallFindingView> openRecallFindingsFor(UUID lotId, Set<UUID> visibleFactories) {
        if (lotId == null || visibleFactories == null || visibleFactories.isEmpty()) return List.of();
        return jdbc.query("""
                select f.recall_id, r.no as recall_no, f.factory_id, f.status
                  from qc.recall_finding f
                  join qc.recall r on r.id = f.recall_id
                 where f.lot_id = :lot and f.factory_id in (:factories) and f.status in ('FOUND', 'QUARANTINED')
                 order by r.opened_at desc, r.no""", new MapSqlParameterSource("lot", lotId).addValue("factories", visibleFactories),
                (rs, n) -> new RecallFindingView(rs.getObject("recall_id", UUID.class), rs.getString("recall_no"),
                        rs.getObject("factory_id", UUID.class), rs.getString("status")));
    }
}
