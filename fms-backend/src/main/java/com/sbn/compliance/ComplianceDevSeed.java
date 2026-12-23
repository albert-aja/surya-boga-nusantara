package com.sbn.compliance;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Development data: the compliance rows (Halal required, sample BPOM number) of the sample packaging items that
 * {@code com.sbn.devseed.PackagingDevSeed} creates. Lives here because only this module may touch the compliance tables.
 * Runs only with the {@code dev-seed} profile, after the item seed, and is safe to run again. The BPOM number is a sample.
 */
@Profile("dev-seed")
@Order(2)
@Component
class ComplianceDevSeed implements ApplicationRunner {

    private final JdbcTemplate jdbc;

    ComplianceDevSeed(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        jdbc.update("""
                insert into compliance.item_compliance(item_id, halal_required)
                select id, true from item.item where code ~ '^(VELO|LOKA|TEYA)-' and kind = 'FINISHED_GOOD'
                on conflict (item_id) do nothing""");
        jdbc.update("""
                insert into compliance.item_release_rule(item_id, bpom_reg_no)
                select id, 'BPOM RI MD 000000000000' from item.item where code ~ '^(VELO|LOKA|TEYA)-' and kind = 'FINISHED_GOOD'
                on conflict (item_id) do nothing""");
    }
}
