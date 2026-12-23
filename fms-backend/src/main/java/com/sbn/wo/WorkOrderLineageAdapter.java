package com.sbn.wo;

import com.sbn.platform.trace.LotLineagePort;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lot lineage through work orders: inputs are ISSUE/CONSUME movements, outputs are OUTPUT movements, joined per work order. */
@Service
@Transactional(readOnly = true)
class WorkOrderLineageAdapter implements LotLineagePort {

    private static final RowMapper<Edge> EDGE = (rs, n) -> new Edge(rs.getObject("wo_id", UUID.class), rs.getString("wo_no"),
            rs.getObject("factory_id", UUID.class), rs.getObject("input_lot", UUID.class), rs.getObject("output_lot", UUID.class), rs.getBoolean("confirmed"));

    private static final String BASE = """
            select w.id as wo_id, w.no as wo_no, w.factory_id, i.lot_id as input_lot, o.lot_id as output_lot,
                   (select count(distinct x.lot_id) = 1 from wo.wo_movement x
                     where x.wo_id = w.id and x.item_id = i.item_id and x.kind in ('ISSUE', 'CONSUME'))
                   and not exists (select 1 from wo.wo_movement r
                     where r.wo_id = w.id and r.lot_id = i.lot_id and r.kind in ('RETURN', 'SCRAP'))
                   and bool_or(i.recorded_at <= o.recorded_at) as confirmed
              from wo.wo_movement i
              join wo.work_order w on w.id = i.wo_id
              join wo.wo_movement o on o.wo_id = w.id and o.kind = 'OUTPUT' and o.lot_id is not null
             where i.kind in ('ISSUE', 'CONSUME') and i.lot_id is not null and i.lot_id <> o.lot_id
               and w.factory_id in (:factories)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    WorkOrderLineageAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Edge> downstream(Collection<UUID> inputLotIds, Set<UUID> visibleFactories) {
        return query(" and i.lot_id in (:lots)", inputLotIds, visibleFactories);
    }

    @Override
    public List<Edge> upstream(Collection<UUID> outputLotIds, Set<UUID> visibleFactories) {
        return query(" and o.lot_id in (:lots)", outputLotIds, visibleFactories);
    }

    private List<Edge> query(String lotFilter, Collection<UUID> lots, Set<UUID> factories) {
        if (lots == null || lots.isEmpty() || factories == null || factories.isEmpty()) return List.of();
        return jdbc.query(BASE + lotFilter + " group by w.id, w.no, w.factory_id, i.lot_id, i.item_id, o.lot_id order by w.no, i.lot_id, o.lot_id",
                new MapSqlParameterSource("lots", lots).addValue("factories", factories), EDGE);
    }
}
