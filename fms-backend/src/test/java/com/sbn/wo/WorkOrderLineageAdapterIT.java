package com.sbn.wo;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.platform.trace.LotLineagePort;
import com.sbn.support.PostgresIT;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Needs Docker (Testcontainers). Fixture columns come from V13 and IncomingQcFlowIT; not run against a database yet. */
class WorkOrderLineageAdapterIT extends PostgresIT {

    @Autowired LotLineagePort port;
    @Autowired JdbcTemplate jdbc;

    private UUID lot(UUID item, String no) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into inv.lot(id, item_id, lot_no, origin, status) values (?, ?, ?, 'PRODUCTION', 'AVAILABLE')", id, item, no);
        return id;
    }

    private void movement(UUID wo, String kind, UUID reqId, UUID item, UUID lot, int idx) {
        jdbc.update("insert into wo.wo_movement(id, wo_id, kind, batch_id, line_idx, doc_no, requirement_id, item_id, item_code, lot_id, lot_no, qty, uom, qty_base) "
                + "values (?, ?, ?, ?, ?, 'DOC', ?, ?, 'X', ?, 'L', 1, 'PCS', 1)", UUID.randomUUID(), wo, kind, UUID.randomUUID(), idx, reqId, item, lot);
    }

    @Test
    void linksEveryInputLotToEveryOutputLotOfTheSameWorkOrder() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID(), f = UUID.randomUUID(), wh = UUID.randomUUID(), item = UUID.randomUUID(), wo = UUID.randomUUID(), req = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OW" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LW" + tag);
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'F')", f, org, le, "FW" + tag);
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'W1', 'W')", wh, f);
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'X', 'FINISHED_GOOD', 'PCS', true)", item, "WL" + tag);
        jdbc.update("insert into wo.work_order(id, no, factory_id, item_id, item_code, item_name, planned_qty, uom, planned_base_qty, status, output_warehouse_id) "
                + "values (?, ?, ?, ?, 'FG', 'X', 5, 'PCS', 5, 'IN_PROGRESS', ?)", wo, "WO-" + tag, f, item, wh);
        jdbc.update("insert into wo.wo_material_requirement(id, wo_id, line_no, component_item_id, component_code, component_name, required_qty, uom, issue_method) "
                + "values (?, ?, 1, ?, 'RM', 'Raw', 5, 'PCS', 'MANUAL')", req, wo, item);
        UUID l1 = lot(item, "L1-" + tag), l2 = lot(item, "L2-" + tag), o1 = lot(item, "O1-" + tag), o2 = lot(item, "O2-" + tag);
        movement(wo, "ISSUE", req, item, l1, 1);
        movement(wo, "CONSUME", req, item, l2, 2);
        movement(wo, "OUTPUT", null, item, o1, 3);
        movement(wo, "OUTPUT", null, item, o2, 4);
        assertThat(port.downstream(List.of(l1), Set.of(f))).extracting(LotLineagePort.Edge::outputLotId).containsExactlyInAnyOrder(o1, o2);
        assertThat(port.upstream(List.of(o1), Set.of(f))).extracting(LotLineagePort.Edge::inputLotId).containsExactlyInAnyOrder(l1, l2);
        assertThat(port.downstream(List.of(l1), Set.of(UUID.randomUUID()))).isEmpty();
        assertThat(port.downstream(List.of(), Set.of(f))).isEmpty();
        // two input lots and two output lots: nothing is certain, but no link is dropped
        assertThat(port.downstream(List.of(l1), Set.of(f))).extracting(LotLineagePort.Edge::confirmed).containsOnly(false);
        // a second item issued from a single lot is in every output, so those links are confirmed
        UUID other = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'Y', 'RAW_MATERIAL', 'PCS', true)", other, "WL2" + tag);
        UUID salt = lot(other, "S1-" + tag);
        movement(wo, "CONSUME", req, other, salt, 5);
        // consumed after both outputs were recorded: possible only
        assertThat(port.downstream(List.of(salt), Set.of(f))).extracting(LotLineagePort.Edge::confirmed).containsOnly(false);
        UUID o3 = lot(item, "O3-" + tag);
        movement(wo, "OUTPUT", null, item, o3, 7);
        assertThat(port.downstream(List.of(salt), Set.of(f))).filteredOn(e -> e.outputLotId().equals(o3))
                .extracting(LotLineagePort.Edge::confirmed).containsExactly(true);
        // part of it came back: no longer certain where the rest went
        movement(wo, "RETURN", req, other, salt, 6);
        assertThat(port.downstream(List.of(salt), Set.of(f))).extracting(LotLineagePort.Edge::confirmed).containsOnly(false);
    }
}
