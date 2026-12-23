package com.pms.packaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.support.PostgresIT;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** Needs Docker (Testcontainers). */
class PackagingSchemaIT extends PostgresIT {

    @Autowired JdbcTemplate jdbc;

    private UUID spec(UUID item, String market) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into packaging.spec(id, item_id, market) values (?, ?, ?)", id, item, market);
        return id;
    }

    private void version(UUID spec, int no, String status) {
        jdbc.update("""
                insert into packaging.spec_version(id, spec_id, version_no, status, content, effective_from, created_by)
                values (?, ?, ?, ?, '{}'::jsonb, current_date, ?)""", UUID.randomUUID(), spec, no, status, UUID.randomUUID());
    }

    private void plant(UUID factory, String code, int no, String status) {
        jdbc.update("""
                insert into packaging.plant_profile(id, factory_id, plant_code, version_no, status, company_name, address_lines,
                                                    shared_line_allergens, effective_from, created_by)
                values (?, ?, ?, ?, ?, 'PT Test', '["Jl. Test 1"]'::jsonb, '{"id":"susu","en":"milk"}'::jsonb, current_date, ?)""",
                UUID.randomUUID(), factory, code, no, status, UUID.randomUUID());
    }

    private List<String> grants(String role) {
        return jdbc.queryForList("""
                select rp.permission_code from iam.role_permission rp join iam.role r on r.id = rp.role_id
                 where r.code = ? and rp.permission_code like 'PACKAGING_%' order by 1""", String.class, role);
    }

    private List<String> policySteps(String docType) {
        return jdbc.queryForList("""
                select s.approver_permission from approval.policy p join approval.policy_step s on s.policy_id = p.id
                 where p.doc_type = ? and p.status = 'ACTIVE'""", String.class, docType);
    }

    @Test
    void marketMustBeDomesticOrTwoLetterExport() {
        spec(UUID.randomUUID(), "DOMESTIC_ID");
        spec(UUID.randomUUID(), "EXPORT_SG");
        for (String bad : List.of("EXPORT_SINGAPORE", "EXPORT_sg", "RETAIL")) {
            assertThatThrownBy(() -> spec(UUID.randomUUID(), bad)).as(bad).isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Test
    void oneSpecPerItemAndMarket() {
        UUID item = UUID.randomUUID();
        spec(item, "DOMESTIC_ID");
        assertThatThrownBy(() -> spec(item, "DOMESTIC_ID")).isInstanceOf(DataIntegrityViolationException.class);
        spec(item, "EXPORT_SG");
    }

    @Test
    void onlyOneActiveVersionPerSpec() {
        UUID spec = spec(UUID.randomUUID(), "DOMESTIC_ID");
        version(spec, 1, "SUPERSEDED");
        version(spec, 2, "ACTIVE");
        assertThatThrownBy(() -> version(spec, 3, "ACTIVE")).isInstanceOf(DataIntegrityViolationException.class);
        version(spec, 3, "DRAFT");
    }

    @Test
    void onlyOneActivePlantProfileForAFactoryAndForACode() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        // The ITs share one database, and the dev seed may hold an ACTIVE TNG: use a code of our own.
        String code = "Z" + UUID.randomUUID().toString().replaceAll("[^A-F]", "A").substring(0, 5);
        plant(a, code, 1, "ACTIVE");
        assertThatThrownBy(() -> plant(a, code, 2, "ACTIVE")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> plant(b, code, 1, "ACTIVE")).isInstanceOf(DataIntegrityViolationException.class);
        plant(b, code, 1, "DRAFT");
        plant(a, code, 3, "SUPERSEDED");
    }

    @Test
    void grantsAndPolicies() {
        assertThat(grants("SUPER_ADMIN")).containsExactly("PACKAGING_APPROVE", "PACKAGING_MANAGE", "PACKAGING_VIEW");
        assertThat(grants("FACTORY_MANAGER")).containsExactly("PACKAGING_VIEW");
        assertThat(grants("VIEWER")).containsExactly("PACKAGING_VIEW");
        assertThat(policySteps("PACKAGING_SPEC")).containsExactly("PACKAGING_APPROVE");
        assertThat(policySteps("PLANT_PRINT_PROFILE")).containsExactly("PACKAGING_APPROVE");
    }
}
