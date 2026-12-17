package com.pms.compliance;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage port for the compliance module (certificates and per-item flags). */
interface ComplianceStore {
    void insertCert(HalalCertificate cert);

    Optional<HalalCertificate> findCert(UUID id);

    boolean certExists(UUID supplierId, String certNo);

    void setCertStatus(UUID id, String status);

    List<HalalCertificate> listCerts(UUID supplierId);

    /** ACTIVE certificates of the supplier that are supplier-wide or for this item. */
    List<HalalCertificate> activeCerts(UUID supplierId, UUID itemId);

    void upsertHalalRequired(UUID itemId, boolean required);

    boolean halalRequired(UUID itemId);
}
