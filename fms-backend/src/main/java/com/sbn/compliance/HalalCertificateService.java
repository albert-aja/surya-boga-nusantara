package com.sbn.compliance;

import com.sbn.engine.rules.CertWindow;
import com.sbn.item.ItemQuery;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.ConflictException;
import com.sbn.platform.web.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Halal certificates and the per-item "Halal required" flag. */
@Service
public class HalalCertificateService {

    private final ComplianceStore store;
    private final ItemQuery items;

    HalalCertificateService(ComplianceStore store, ItemQuery items) {
        this.store = store;
        this.items = items;
    }

    @Transactional
    HalalCertificate create(CertRequest req) {
        if (req.certNo() == null || req.certNo().isBlank()) {
            throw new BusinessRuleException("CERT_NUMBER_REQUIRED", "Certificate number is required");
        }
        if (req.validTo().isBefore(req.validFrom())) {
            throw new BusinessRuleException("CERT_DATES_INVALID", "validTo must not be before validFrom");
        }
        if (req.itemId() != null && items.find(req.itemId()).isEmpty()) {
            throw new NotFoundException("Item not found");
        }
        String no = req.certNo().trim();
        if (store.certExists(req.supplierId(), no)) {
            throw new ConflictException("This supplier already has certificate " + no);
        }
        HalalCertificate c = new HalalCertificate(UUID.randomUUID(), req.supplierId(), req.itemId(), no,
                req.issuer().trim(), req.validFrom(), req.validTo(), "ACTIVE");
        store.insertCert(c);
        return c;
    }

    @Transactional
    HalalCertificate revoke(UUID id) {
        HalalCertificate c = store.findCert(id).orElseThrow(() -> new NotFoundException("Certificate not found"));
        store.setCertStatus(id, "REVOKED");
        return store.findCert(id).orElse(c);
    }

    @Transactional(readOnly = true)
    List<HalalCertificate> list(UUID supplierId) {
        return store.listCerts(supplierId);
    }

    /** Validity windows of the supplier's ACTIVE certificates that cover this item (supplier-wide or item-specific). */
    @Transactional(readOnly = true)
    public List<CertWindow> activeCertWindows(UUID supplierId, UUID itemId) {
        return store.activeCerts(supplierId, itemId).stream()
                .map(c -> new CertWindow(c.validFrom(), c.validTo())).toList();
    }

    @Transactional
    void setHalalRequired(UUID itemId, boolean required) {
        com.sbn.item.ItemInfo item = items.find(itemId).orElseThrow(() -> new NotFoundException("Item not found"));
        if (required && !item.lotTracked()) {
            throw new BusinessRuleException("HALAL_NEEDS_LOT_TRACKING",
                    "Item " + item.code() + " is not lot tracked; turn on lot tracking first so a failed Halal check can hold the lot");
        }
        store.upsertHalalRequired(itemId, required);
    }

    @Transactional(readOnly = true)
    public boolean isHalalRequired(UUID itemId) {
        return store.halalRequired(itemId);
    }
}
