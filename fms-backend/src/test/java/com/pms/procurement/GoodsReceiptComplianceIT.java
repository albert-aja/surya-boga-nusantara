package com.pms.procurement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.compliance.ComplianceTestAccess;
import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProcessProfileService;
import com.pms.support.PostgresIT;
import com.pms.support.TestUsers;
import com.pms.support.TestUsers.User;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Needs Docker (Testcontainers). Halal gate on goods receipt posting. */
@AutoConfigureMockMvc
class GoodsReceiptComplianceIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProcessProfileService profiles;
    @Autowired ComplianceTestAccess compliance;

    UUID fa, wa, supplier, item;
    User receiver;

    @BeforeEach
    void fixture() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID(), bin = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OH" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LH" + tag);
        fa = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'F')", fa, org, le, "HA" + tag);
        wa = UUID.randomUUID();
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'W1', 'W')", wa, fa);
        jdbc.update("insert into org.bin(id, warehouse_id, code) values (?, ?, 'B1')", bin, wa);
        supplier = UUID.randomUUID();
        jdbc.update("insert into proc.supplier(id, code, name, active) values (?, ?, 'Sup', true)", supplier, "S" + tag);
        item = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'Flour', 'RAW_MATERIAL', 'KG', true)",
                item, "FL" + tag);
        jdbc.update("insert into item.item_factory(id, item_id, factory_id, active) values (?, ?, ?, true)", UUID.randomUUID(), item, fa);
        receiver = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fa);
        ProcessProfile p = profiles.create(fa, "HALAL_CERT_GATE", null, LocalDate.now().minusDays(1), Map.of("expiringSoonDays", 30));
        profiles.activate(p.getId());
        compliance.requireHalal(item);
    }

    private UUID createReceipt(String lotExtra) throws Exception {
        String body = "{\"warehouseId\":\"" + wa + "\",\"supplierId\":\"" + supplier + "\",\"deliveryNoteNo\":\"DN-1\",\"lines\":[{\"itemId\":\""
                + item + "\",\"qty\":5,\"uom\":\"KG\"" + lotExtra + "}]}";
        String json = mvc.perform(post("/api/v1/goods-receipts").header("Authorization", receiver.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.replaceAll(".*?\"id\":\"([0-9a-f-]{36})\".*", "$1"));
    }

    private org.springframework.test.web.servlet.ResultActions postReceipt(UUID id) throws Exception {
        return mvc.perform(post("/api/v1/goods-receipts/" + id + "/post").header("Authorization", receiver.bearer())
                .header("Idempotency-Key", UUID.randomUUID()));
    }

    @Test
    void halalItemWithoutCertificateIsHeldInQuarantine() throws Exception {
        UUID id = createReceipt(",\"lotNo\":\"L-1\"");
        postReceipt(id).andExpect(status().isOk());
        String lotStatus = jdbc.queryForObject("select status from inv.lot where item_id = ? and lot_no = 'L-1'", String.class, item);
        assertThat(lotStatus).isEqualTo("QUARANTINE");
        Integer holds = jdbc.queryForObject("select count(*) from compliance.lot_hold where factory_id = ? and status = 'OPEN'", Integer.class, fa);
        assertThat(holds).isEqualTo(1);
    }

    @Test
    void blockedLineWithoutLotNumberIsRejected() throws Exception {
        UUID id = createReceipt("");
        postReceipt(id).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void validCertificateLetsTheLotThrough() throws Exception {
        compliance.addCert(supplier, "CERT-" + UUID.randomUUID(), LocalDate.now().minusDays(10), LocalDate.now().plusYears(1));
        UUID id = createReceipt(",\"lotNo\":\"L-2\"");
        postReceipt(id).andExpect(status().isOk());
        String lotStatus = jdbc.queryForObject("select status from inv.lot where item_id = ? and lot_no = 'L-2'", String.class, item);
        assertThat(lotStatus).isEqualTo("AVAILABLE");
    }
}
