package com.sbn.wo;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.inventory.InventoryClass;
import com.sbn.inventory.InventoryPostingService;
import com.sbn.inventory.LotSpec;
import com.sbn.inventory.MovementKind;
import com.sbn.inventory.PostingCommand;
import com.sbn.support.PostgresIT;
import com.sbn.support.TestDecoderConfig;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

@AutoConfigureMockMvc
@Import(TestDecoderConfig.class)
class OperationalReportsApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired InventoryPostingService posting;
    @Autowired TransactionTemplate tx;

    UUID fa, fb, whA, binA, wsWithData, wsNoShift, fgItemId;
    User mgrA, viewerA, mgrB;
    LocalDate today;

    @BeforeEach
    void fixture() {
        today = LocalDate.now(ZoneOffset.UTC);
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "ORP" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LRP" + tag);
        fa = UUID.randomUUID();
        fb = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FA')", fa, org, le, "FRA" + tag);
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FB')", fb, org, le, "FRB" + tag);

        whA = UUID.randomUUID();
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'WA', 'WH A')", whA, fa);
        binA = UUID.randomUUID();
        jdbc.update("insert into org.bin(id, warehouse_id, code) values (?, ?, 'B1')", binA, whA);

        wsWithData = UUID.randomUUID();
        wsNoShift = UUID.randomUUID();
        jdbc.update("insert into org.workstation(id, factory_id, code, name, type) values (?, ?, 'AA-WS1', 'Press 1', 'ASSEMBLY')", wsWithData, fa);
        jdbc.update("insert into org.workstation(id, factory_id, code, name, type) values (?, ?, 'ZZ-WS2', 'Unscheduled Line', 'PACKING')", wsNoShift, fa);

        UUID shiftId = UUID.randomUUID();
        jdbc.update("""
                insert into org.shift(id, factory_id, code, name, start_time, end_time, break_minutes, crosses_midnight, active)
                values (?, ?, 'DAY', 'Day', ?, ?, 0, false, true)""",
                shiftId, fa, Time.valueOf(LocalTime.of(8, 0)), Time.valueOf(LocalTime.of(16, 0)));
        jdbc.update("insert into org.workstation_shift(workstation_id, shift_id, effective_from, active) values (?, ?, ?, true)",
                wsWithData, shiftId, Date.valueOf(today.minusDays(10)));

        fgItemId = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, status) values (?, ?, 'Finished Unit', 'FINISHED_GOOD', 'PCS', 'ACTIVE')",
                fgItemId, "RP-FG-" + tag);
        jdbc.update("insert into item.item_factory(id, item_id, factory_id, active) values (?, ?, ?, true)", UUID.randomUUID(), fgItemId, fa);
        jdbc.update("update item.item set is_lot_tracked = true where id = ?", fgItemId);

        // Stock balance
        Instant now = Instant.now();
        tx.executeWithoutResult(st -> posting.post(new PostingCommand(
                fa, whA, binA, fgItemId, InventoryClass.FG, MovementKind.OUTPUT,
                new BigDecimal("12"), "PCS",
                new LotSpec("RP-LOT-" + tag, null, now, now.plus(90, ChronoUnit.DAYS)),
                List.of(), "WO", UUID.randomUUID(), "1", UUID.randomUUID(), null)));

        // Routing op with ideal_cycle_seconds = 60 and COMPLETED WO + OUTPUT movement
        UUID rtg = UUID.randomUUID(), rtgVer = UUID.randomUUID(), rtgOp = UUID.randomUUID();
        jdbc.update("insert into rtg.routing(id, item_id) values (?, ?)", rtg, fgItemId);
        jdbc.update("insert into rtg.routing_version(id, routing_id, version_no) values (?, ?, 1)", rtgVer, rtg);
        jdbc.update("""
                insert into rtg.routing_operation(id, routing_version_id, seq, name, workstation_type, setup_min, run_min_per_unit, ideal_cycle_seconds)
                values (?, ?, 10, 'Assemble', 'ASSEMBLY', 0, 1, 60)""", rtgOp, rtgVer);
        jdbc.update("update rtg.routing_version set status = 'APPROVED' where id = ?", rtgVer);
        jdbc.update("update rtg.routing set current_version_id = ? where id = ?", rtgVer, rtg);

        UUID woId = UUID.randomUUID();
        jdbc.update("""
                insert into wo.work_order(id, no, factory_id, item_id, item_code, item_name, planned_qty, uom, planned_base_qty, status, planned_start, planned_end, actual_start, actual_end, completed_base_qty)
                values (?, ?, ?, ?, ?, 'Finished Unit', 10, 'PCS', 10, 'COMPLETED', ?, ?, ?, ?, 10)""",
                woId, "WO/RP/" + tag, fa, fgItemId, "RP-FG-" + tag,
                Date.valueOf(today.minusDays(1)), Date.valueOf(today),
                Timestamp.from(now.minus(4, ChronoUnit.HOURS)), Timestamp.from(now));
        jdbc.update("""
                insert into wo.wo_operation(id, wo_id, seq, routing_operation_id, name, workstation_type, workstation_id, workstation_code, status, qc_required, planned_minutes)
                values (?, ?, 10, ?, 'Assemble', 'ASSEMBLY', ?, 'AA-WS1', 'DONE', false, 10)""",
                UUID.randomUUID(), woId, rtgOp, wsWithData);
        jdbc.update("""
                insert into wo.wo_movement(id, wo_id, kind, batch_id, line_idx, doc_no, item_id, item_code, qty, uom, qty_base, recorded_at)
                values (?, ?, 'OUTPUT', ?, 1, 'OUT-1', ?, ?, 10, 'PCS', 10, ?)""",
                UUID.randomUUID(), woId, UUID.randomUUID(), fgItemId, "RP-FG-" + tag, Timestamp.from(now));

        // QC inspection + defect
        UUID planId = UUID.randomUUID(), inspId = UUID.randomUUID();
        jdbc.update("""
                insert into qc.inspection_plan(id, code, name, applies_to, item_id, plan_version, status)
                values (?, ?, 'Final Check', 'FINAL', ?, 1, 'ACTIVE')""",
                planId, "QCP-" + tag, fgItemId);
        jdbc.update("""
                insert into qc.inspection(id, no, plan_id, plan_code, plan_version, inspection_type, factory_id, subject_type, subject_id, item_id, status, started_at)
                values (?, ?, ?, ?, 1, 'FINAL', ?, 'WO_OUTPUT', ?, ?, 'FAILED', ?)""",
                inspId, "INS-" + tag, planId, "QCP-" + tag, fa, woId, fgItemId, Timestamp.from(now));
        UUID defectCodeId = jdbc.queryForObject("select id from qc.defect_code where code = 'DIM-OUT'", UUID.class);
        jdbc.update("""
                insert into qc.defect(id, inspection_id, defect_code_id, qty, severity, recorded_at)
                values (?, ?, ?, 3, 'MAJOR', ?)""",
                UUID.randomUUID(), inspId, defectCodeId, Timestamp.from(now));

        mgrA = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fa);
        viewerA = TestUsers.create(jdbc, "VIEWER", "FACTORY", fa);
        mgrB = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fb);
    }

    @Test
    void returnsScopedOperationalReportsAndEnforcesExportPermission() throws Exception {
        mvc.perform(get("/api/v1/reports/inventory").param("factoryId", fa.toString()).header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOnHandBase").value(12))
                .andExpect(jsonPath("$.rows", hasSize(1)));

        mvc.perform(get("/api/v1/reports/production").param("factoryId", fa.toString()).header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOutputQtyBase").value(10))
                .andExpect(jsonPath("$.completedOnTimeCount").value(1))
                .andExpect(jsonPath("$.onTimePct").value(100.0));

        mvc.perform(get("/api/v1/reports/oee")
                        .param("factoryId", fa.toString())
                        .param("from", today.toString())
                        .param("to", today.toString())
                        .header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.computedWorkstations").value(1))
                .andExpect(jsonPath("$.insufficientDataWorkstations").value(1))
                .andExpect(jsonPath("$.workstations[0].dataStatus").value("COMPUTED"))
                .andExpect(jsonPath("$.workstations[1].dataStatus").value("INSUFFICIENT_DATA"));

        mvc.perform(get("/api/v1/reports/quality").param("factoryId", fa.toString()).header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failedInspections").value(1))
                .andExpect(jsonPath("$.topDefects[0].code").value("DIM-OUT"));

        // Viewer lacks REPORT_EXPORT -> 403
        mvc.perform(get("/api/v1/reports/inventory.csv").param("factoryId", fa.toString()).header("Authorization", viewerA.bearer()))
                .andExpect(status().isForbidden());

        // Manager exports CSV -> 200 text/csv
        mvc.perform(get("/api/v1/reports/oee.csv")
                        .param("factoryId", fa.toString())
                        .param("from", today.toString())
                        .param("to", today.toString())
                        .header("Authorization", mgrA.bearer()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(content().string(containsString("AA-WS1")))
                .andExpect(content().string(containsString("INSUFFICIENT_DATA")));

        // Out-of-scope factory -> 404
        mvc.perform(get("/api/v1/reports/production").param("factoryId", fa.toString()).header("Authorization", mgrB.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void outputPlanSetsWhatWasDueAgainstWhatWasMadeEachDay() throws Exception {
        jdbc.update("update org.factory set timezone = 'UTC' where id = ?", fa);
        // a cancelled order is not part of the plan
        jdbc.update("""
                insert into wo.work_order(id, no, factory_id, item_id, item_code, item_name, planned_qty, uom, planned_base_qty, status, planned_end)
                values (?, ?, ?, ?, 'X', 'X', 99, 'PCS', 99, 'CANCELLED', ?)""",
                UUID.randomUUID(), "WO/CX/" + fgItemId.toString().substring(0, 8), fa, fgItemId, Date.valueOf(today));

        mvc.perform(get("/api/v1/reports/output-plan").param("factoryId", fa.toString()).header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.to").value(today.toString()))
                .andExpect(jsonPath("$.from").value(today.minusDays(6).toString()))
                .andExpect(jsonPath("$.rows", hasSize(1)))
                .andExpect(jsonPath("$.rows[0].date").value(today.toString()))
                .andExpect(jsonPath("$.rows[0].uom").value("PCS"))
                .andExpect(jsonPath("$.rows[0].planned").value(10))
                .andExpect(jsonPath("$.rows[0].actual").value(10));

        mvc.perform(get("/api/v1/reports/output-plan").header("Authorization", mgrB.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows", hasSize(0)));
        mvc.perform(get("/api/v1/reports/output-plan").param("days", "91").header("Authorization", viewerA.bearer()))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void downtimeCausesAddUpMinutesPerCategoryWithinTheCallersFactories() throws Exception {
        UUID mech = jdbc.queryForObject("select id from wo.downtime_category where code = 'MECH'", UUID.class);
        UUID changeover = jdbc.queryForObject("select id from wo.downtime_category where code = 'CHGO'", UUID.class);
        downtime(mech, "MECH", false, 600);
        downtime(mech, "MECH", false, 300);
        downtime(changeover, "CHGO", true, 1800);

        mvc.perform(get("/api/v1/reports/downtime-causes").header("Authorization", mgrA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].code").value("CHGO"))
                .andExpect(jsonPath("$[0].name").value("Changeover / setup"))
                .andExpect(jsonPath("$[0].planned").value(true))
                .andExpect(jsonPath("$[0].minutes").value(30))
                .andExpect(jsonPath("$[1].minutes").value(15));

        mvc.perform(get("/api/v1/reports/downtime-causes").header("Authorization", mgrB.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    private void downtime(UUID categoryId, String code, boolean planned, int seconds) {
        Instant start = Instant.now().minus(1, ChronoUnit.HOURS);
        jdbc.update("""
                insert into wo.downtime_event(id, factory_id, workstation_id, workstation_code, category_id, category_code, planned, started_at, ended_at, duration_seconds, recorded_by)
                values (?, ?, ?, 'AA-WS1', ?, ?, ?, ?, ?, ?, ?)""",
                UUID.randomUUID(), fa, wsWithData, categoryId, code, planned,
                Timestamp.from(start), Timestamp.from(start.plusSeconds(seconds)), seconds, UUID.randomUUID());
    }

    @Test
    void lotAttentionCountsQuarantinedAndExpiringStockTheCallerHolds() throws Exception {
        // the fixture lot expires in 90 days: not yet a concern
        mvc.perform(get("/api/v1/stock/lot-attention").header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quarantined").value(0))
                .andExpect(jsonPath("$.expiringSoon").value(0))
                .andExpect(jsonPath("$.lots", hasSize(0)));

        mvc.perform(get("/api/v1/stock/lot-attention").param("days", "120").header("Authorization", viewerA.bearer()))
                .andExpect(jsonPath("$.expiringSoon").value(1))
                .andExpect(jsonPath("$.lots[0].status").value("AVAILABLE"));

        jdbc.update("update inv.lot set status = 'QUARANTINE' where item_id = ?", fgItemId);
        mvc.perform(get("/api/v1/stock/lot-attention").header("Authorization", viewerA.bearer()))
                .andExpect(jsonPath("$.quarantined").value(1))
                .andExpect(jsonPath("$.lots[0].status").value("QUARANTINE"));
        mvc.perform(get("/api/v1/stock/lot-attention").header("Authorization", mgrB.bearer()))
                .andExpect(jsonPath("$.quarantined").value(0));
    }
}
