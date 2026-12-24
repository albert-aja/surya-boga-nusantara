package com.sbn.packaging;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.support.PostgresIT;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Printed packaging made in-house: an ordinary work order whose output is a PACKAGING item. */
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class ConversionWorkOrderIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    UUID fa, whA, film, raw;
    User admin;

    @BeforeEach
    void fixture() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OCW" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LCW" + tag);
        fa = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'F')", fa, org, le, "FCW" + tag);
        whA = UUID.randomUUID();
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'WA', 'W')", whA, fa);
        film = item("PACKAGING");
        raw = item("RAW_MATERIAL");
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
    }

    private UUID item(String kind) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'Conv item', ?, 'PCS', true)",
                id, "C" + id.toString().substring(0, 10).toUpperCase(), kind);
        jdbc.update("insert into item.item_factory(id, item_id, factory_id, active) values (?, ?, ?, true)", UUID.randomUUID(), id, fa);
        return id;
    }

    private ResultActions send(MockHttpServletRequestBuilder req, User by, String body) throws Exception {
        req.header("Authorization", by.bearer());
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(req);
    }

    private void approvedBom(UUID item) {
        UUID bom = UUID.randomUUID(), version = UUID.randomUUID();
        jdbc.update("insert into bom.bom(id, item_id) values (?, ?)", bom, item);
        jdbc.update("insert into bom.bom_version(id, bom_id, version_no, base_qty, base_uom, yield_pct) values (?, ?, 1, 1, 'PCS', 100)", version, bom);
        jdbc.update("insert into bom.bom_line(bom_version_id, line_no, component_item_id, qty_per_base, uom, scrap_pct) values (?, 1, ?, 1, 'PCS', 0)", version, raw);
        jdbc.update("update bom.bom_version set status = 'APPROVED' where id = ?", version);
        jdbc.update("update bom.bom set current_version_id = ? where id = ?", version, bom);
    }

    private String woBody(UUID item) {
        return "{\"factoryId\":\"" + fa + "\",\"itemId\":\"" + item + "\",\"plannedQty\":10,\"uom\":\"PCS\",\"outputWarehouseId\":\"" + whA + "\"}";
    }

    private UUID createWo(UUID item) throws Exception {
        String json = send(post("/api/v1/work-orders"), admin, woBody(item)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.replaceAll(".*?\"id\":\"([0-9a-f-]{36})\".*", "$1"));
    }

    @Test
    void aPrintedPackagingItemCanHaveABomRoutingPlanAndWorkOrder() throws Exception {
        UUID other = item("PACKAGING");
        send(post("/api/v1/boms"), admin, "{\"itemId\":\"" + other + "\",\"content\":{\"baseQty\":1,\"baseUom\":\"PCS\",\"yieldPct\":100,\"changeNote\":\"n\","
                + "\"lines\":[{\"componentItemId\":\"" + raw + "\",\"qtyPerBase\":1,\"uom\":\"PCS\"}]}}").andExpect(status().isCreated());
        send(post("/api/v1/routings"), admin, "{\"itemId\":\"" + film + "\",\"content\":{\"changeNote\":\"n\",\"operations\":["
                + "{\"seq\":10,\"name\":\"Print\",\"workstationType\":\"PRINT\",\"setupMin\":1,\"runMinPerUnit\":1}]}}").andExpect(status().isCreated());
        LocalDate from = LocalDate.now();
        send(post("/api/v1/production-plans"), admin, """
                {"factoryId":"%s","name":"Film run","periodFrom":"%s","periodTo":"%s",
                 "lines":[{"itemId":"%s","plannedQty":10,"uom":"PCS","dueDate":"%s","priority":3,"source":"MANUAL","outputWarehouseId":"%s"}]}"""
                .formatted(fa, from, from.plusDays(7), film, from.plusDays(3), whA)).andExpect(status().isCreated());
        approvedBom(film);
        UUID wo = createWo(film);
        send(post("/api/v1/work-orders/" + wo + "/release"), admin, null).andExpect(status().isOk());
    }

    @Test
    void aRawMaterialStillCannotBeProduced() throws Exception {
        send(post("/api/v1/work-orders"), admin, woBody(raw)).andExpect(status().is4xxClientError());
    }
}
