package com.sbn.qc;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.support.PostgresIT;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Needs Docker (Testcontainers). Which recalls hold a lot. Fixture columns come from V19; not run against a database yet. */
class RecallHoldStoreIT extends PostgresIT {

    @Autowired RecallHoldStore store;
    @Autowired JdbcTemplate jdbc;

    private UUID recall(String status, UUID factory) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into qc.recall(id, no, factory_id, status, severity, reason, opened_by, opened_at) values (?, ?, ?, ?, 'MAJOR', 'test', ?, now())",
                id, "RCL-" + id.toString().substring(0, 8), factory, status, UUID.randomUUID());
        return id;
    }

    private UUID lot(UUID item) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into inv.lot(id, item_id, lot_no, origin, status) values (?, ?, ?, 'PRODUCTION', 'QUARANTINE')", id, item, "L-" + id.toString().substring(0, 8));
        return id;
    }

    private void finding(UUID recall, UUID factory, UUID item, UUID lot, String status) {
        jdbc.update("insert into qc.recall_finding(id, recall_id, factory_id, location_type, location_id, item_id, lot_id, qty, status) values (?, ?, ?, 'WAREHOUSE', ?, ?, ?, 1, ?)",
                UUID.randomUUID(), recall, factory, UUID.randomUUID(), item, lot, status);
    }

    @Test
    void onlyQuarantinedFindingsAndSubjectsOfActiveRecallsHold() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID item = UUID.randomUUID(), factory = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'X', 'FINISHED_GOOD', 'PCS', true)", item, "RH" + tag);
        UUID open = recall("OPEN", factory), closed = recall("CLOSED", factory);
        UUID found = lot(item), quarantined = lot(item), cleared = lot(item), subject = lot(item), inClosed = lot(item);
        finding(open, factory, item, found, "FOUND");
        finding(open, factory, item, quarantined, "QUARANTINED");
        finding(open, factory, item, cleared, "CLEARED");
        jdbc.update("insert into qc.recall_subject(id, recall_id, subject_type, subject_id, subject_ref) values (?, ?, 'LOT', ?, 'x')", UUID.randomUUID(), open, subject);
        finding(closed, factory, item, inClosed, "QUARANTINED");
        assertThat(store.activeHold(found)).isEmpty();
        // traced but not yet quarantined: not a release hold, but it must not be reserved or issued
        assertThat(store.foundRecall(found)).isPresent();
        assertThat(store.foundRecall(cleared)).isEmpty();
        assertThat(store.activeHold(quarantined)).isPresent().get().extracting(RecallHoldStore.Hold::viaSubject).isEqualTo(false);
        assertThat(store.activeHold(cleared)).isEmpty();
        assertThat(store.activeHold(subject)).isPresent().get().extracting(RecallHoldStore.Hold::viaSubject).isEqualTo(true);
        assertThat(store.activeHold(inClosed)).isEmpty();
        assertThat(store.activeHold(UUID.randomUUID())).isEmpty();
    }
}
