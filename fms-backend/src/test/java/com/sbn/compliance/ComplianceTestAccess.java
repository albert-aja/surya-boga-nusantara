package com.sbn.compliance;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Test-only door into package-private compliance services, for integration tests in other packages. */
@Component
public class ComplianceTestAccess {

    private final ComplianceStore store;

    ComplianceTestAccess(ComplianceStore store) {
        this.store = store;
    }

    public void requireHalal(UUID itemId) {
        store.upsertHalalRequired(itemId, true);
    }

    public void addCert(UUID supplierId, String certNo, LocalDate from, LocalDate to) {
        store.insertCert(new HalalCertificate(UUID.randomUUID(), supplierId, null, certNo, "LPPOM", from, to, "ACTIVE"));
    }
}
