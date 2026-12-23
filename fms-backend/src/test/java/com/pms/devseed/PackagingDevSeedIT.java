package com.pms.devseed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.support.PostgresIT;
import com.pms.support.TestUsers;
import com.pms.support.TestUsers.User;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** Needs Docker (Testcontainers). The seed runs once at context start, on top of the factory these tests create first. */
@ActiveProfiles("dev-seed")
@Import(com.pms.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class PackagingDevSeedIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PackagingDevSeed seed;
    @Autowired ApplicationArguments args;

    private static final String SEEDED_ITEMS = "select count(*) from item.item where code ~ '^(VELO|LOKA|TEYA)-' and kind = 'FINISHED_GOOD'";

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    /** One factory coded TNG, then the seed run again: the context-start run found no TNG, so profiles are tested after this. */
    private UUID tngFactory() {
        List<UUID> found = jdbc.queryForList("select id from org.factory where code = 'TNG'", UUID.class);
        if (!found.isEmpty()) return found.get(0);
        UUID org = UUID.randomUUID(), le = UUID.randomUUID(), id = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, 'ODS', 'O')", org);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, 'LDS', 'LE')", le, org);
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, 'TNG', 'Tangerang')", id, org, le);
        seed.run(args);
        return id;
    }

    @Test
    void seedsFortyTwoItemsAndEightyFourActiveSampleSpecs() {
        assertThat(count(SEEDED_ITEMS)).isEqualTo(42);
        String specs = "select count(*) from packaging.spec s join item.item i on i.id = s.item_id where i.code ~ '^(VELO|LOKA|TEYA)-'";
        assertThat(count(specs)).isEqualTo(84);
        assertThat(count("select count(distinct (item_id, market)) from packaging.spec")).isEqualTo(count("select count(*) from packaging.spec"));
        assertThat(count("select count(*) from packaging.spec where market = 'DOMESTIC_ID'")).isEqualTo(42);
        assertThat(count("select count(*) from packaging.spec where market = 'EXPORT_SG'")).isEqualTo(42);
        assertThat(count("select count(*) from packaging.spec_version v join packaging.spec s on s.id = v.spec_id "
                + "where v.status = 'ACTIVE' and v.sample and v.version_no = 1 and s.current_version_id = v.id")).isEqualTo(84);
        assertThat(count("select count(*) from packaging.spec_version")).isEqualTo(84);
        assertThat(count("select count(distinct gtin) from item.item where code ~ '^(VELO|LOKA|TEYA)-'")).isEqualTo(42);
        assertThat(count("select count(*) from compliance.item_compliance c join item.item i on i.id = c.item_id where c.halal_required and i.code ~ '^(VELO|LOKA|TEYA)-'")).isEqualTo(42);
        assertThat(count("select count(*) from compliance.item_release_rule r join item.item i on i.id = r.item_id where r.bpom_reg_no = 'BPOM RI MD 000000000000' and i.code ~ '^(VELO|LOKA|TEYA)-'")).isEqualTo(42);
    }

    @Test
    void everySeededSpecAssemblesAProofAndExportHasNoDomesticValues() throws Exception {
        UUID tng = tngFactory();
        User admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        List<Map<String, Object>> specs = jdbc.queryForList("""
                select s.id, s.market from packaging.spec s join item.item i on i.id = s.item_id where i.code ~ '^(VELO|LOKA|TEYA)-'""");
        assertThat(specs).hasSize(84);
        for (Map<String, Object> s : specs) {
            boolean export = ((String) s.get("market")).startsWith("EXPORT_");
            var result = mvc.perform(get("/api/v1/packaging/specs/{id}/versions/1/proof", s.get("id")).param("factoryId", tng.toString())
                            .header("Authorization", admin.bearer()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.spec_status").value("ACTIVE"))
                    .andExpect(jsonPath("$.sample").value(true));
            if (export) {
                result.andExpect(jsonPath("$['4_market_region'].regulatory.bpom_md").value(org.hamcrest.Matchers.nullValue()))
                        .andExpect(jsonPath("$['4_market_region'].regulatory.sni_standard_back").value(org.hamcrest.Matchers.nullValue()))
                        .andExpect(jsonPath("$['4_market_region'].regulatory.bpom_qr_payload").value(org.hamcrest.Matchers.nullValue()))
                        .andExpect(jsonPath("$['4_market_region'].languages[0]").value("en"));
            } else {
                result.andExpect(jsonPath("$['4_market_region'].regulatory.bpom_md").value("BPOM RI MD 000000000000"));
            }
        }
    }

    @Test
    void seedsAPlantProfileOnlyForExistingFactories() {
        UUID tng = tngFactory();
        assertThat(count("select count(*) from packaging.plant_profile where factory_id = '" + tng + "' and status = 'ACTIVE' and sample and plant_code = 'TNG' "
                + "and halal_cert_id = 'SAMPLE-HALAL-TNG' and company_name = 'PT Surya Boga Nusantara'")).isEqualTo(1);
        assertThat(count("select count(*) from packaging.plant_profile where plant_code = 'NGW'")).isZero();
        assertThat(count("select count(*) from org.factory where code = 'NGW'")).isZero(); // none is created
    }

    @Test
    void runningTwiceAddsNothing() {
        tngFactory();
        int items = count("select count(*) from item.item"), specs = count("select count(*) from packaging.spec"),
                versions = count("select count(*) from packaging.spec_version"), plants = count("select count(*) from packaging.plant_profile"),
                compliance = count("select count(*) from compliance.item_compliance");
        seed.run(args);
        seed.run(args);
        assertThat(count("select count(*) from item.item")).isEqualTo(items);
        assertThat(count("select count(*) from packaging.spec")).isEqualTo(specs);
        assertThat(count("select count(*) from packaging.spec_version")).isEqualTo(versions);
        assertThat(count("select count(*) from packaging.plant_profile")).isEqualTo(plants);
        assertThat(count("select count(*) from compliance.item_compliance")).isEqualTo(compliance);
    }
}
