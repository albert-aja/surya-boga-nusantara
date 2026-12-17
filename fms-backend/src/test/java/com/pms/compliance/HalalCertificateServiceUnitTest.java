package com.pms.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.rules.CertWindow;
import com.pms.item.ItemInfo;
import com.pms.item.ItemQuery;
import com.pms.platform.web.BusinessRuleException;
import com.pms.platform.web.ConflictException;
import com.pms.platform.web.NotFoundException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HalalCertificateServiceUnitTest {

    static class MemStore implements ComplianceStore {
        final List<HalalCertificate> certs = new ArrayList<>();
        final java.util.Map<UUID, Boolean> flags = new java.util.HashMap<>();
        public void insertCert(HalalCertificate c) { certs.add(c); }
        public Optional<HalalCertificate> findCert(UUID id) { return certs.stream().filter(c -> c.id().equals(id)).findFirst(); }
        public boolean certExists(UUID supplierId, String certNo) {
            return certs.stream().anyMatch(c -> c.supplierId().equals(supplierId) && c.certNo().equalsIgnoreCase(certNo));
        }
        public void setCertStatus(UUID id, String status) {
            HalalCertificate c = findCert(id).orElseThrow();
            certs.set(certs.indexOf(c), new HalalCertificate(c.id(), c.supplierId(), c.itemId(), c.certNo(), c.issuer(), c.validFrom(), c.validTo(), status));
        }
        public List<HalalCertificate> listCerts(UUID supplierId) {
            return certs.stream().filter(c -> supplierId == null || c.supplierId().equals(supplierId)).toList();
        }
        public List<HalalCertificate> activeCerts(UUID supplierId, UUID itemId) {
            return certs.stream().filter(c -> c.supplierId().equals(supplierId) && c.status().equals("ACTIVE")
                    && (c.itemId() == null || c.itemId().equals(itemId))).toList();
        }
        public void upsertHalalRequired(UUID itemId, boolean required) { flags.put(itemId, required); }
        public boolean halalRequired(UUID itemId) { return flags.getOrDefault(itemId, false); }
    }

    private static final UUID SUPPLIER = UUID.randomUUID();
    private static final UUID ITEM = UUID.randomUUID();
    private static final UUID NOT_LOT_TRACKED = UUID.randomUUID();
    private final MemStore store = new MemStore();
    private final ItemQuery items = new ItemQuery() {
        public Optional<ItemInfo> find(UUID id) {
            if (id.equals(NOT_LOT_TRACKED)) return Optional.of(new ItemInfo(id, "BOX", "Box", "PCS", false, false, null, true, "PACKAGING"));
            return id.equals(ITEM) ? Optional.of(new ItemInfo(ITEM, "FLOUR", "Flour", "KG", true, false, 365, true, "RAW_MATERIAL")) : Optional.empty();
        }
        public Optional<CategoryInfo> findCategory(UUID id) { return Optional.empty(); }
        public boolean isActiveInFactory(UUID itemId, UUID factoryId) { return true; }
        public List<ReorderTarget> activeReorderTargets() { return List.of(); }
    };
    private final HalalCertificateService service = new HalalCertificateService(store, items);

    private CertRequest req(UUID item, String no, String from, String to) {
        return new CertRequest(SUPPLIER, item, no, "LPPOM", LocalDate.parse(from), LocalDate.parse(to));
    }

    @Test
    void createRejectsBlankNumberAndBackwardsDates() {
        assertThatThrownBy(() -> service.create(req(null, " ", "2026-01-01", "2027-01-01"))).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> service.create(req(null, "C1", "2027-01-01", "2026-01-01"))).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void createRejectsUnknownItemAndDuplicateNumber() {
        assertThatThrownBy(() -> service.create(req(UUID.randomUUID(), "C1", "2026-01-01", "2027-01-01"))).isInstanceOf(NotFoundException.class);
        service.create(req(null, "C1", "2026-01-01", "2027-01-01"));
        assertThatThrownBy(() -> service.create(req(null, "c1", "2026-01-01", "2027-01-01"))).isInstanceOf(ConflictException.class);
    }

    @Test
    void activeWindowsIncludeSupplierWideAndItemSpecificOnly() {
        service.create(req(null, "ALL", "2026-01-01", "2027-01-01"));
        service.create(req(ITEM, "ITEM", "2026-02-01", "2027-02-01"));
        UUID other = UUID.randomUUID();
        store.insertCert(new HalalCertificate(UUID.randomUUID(), SUPPLIER, other, "OTHER", "X", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), "ACTIVE"));
        List<CertWindow> w = service.activeCertWindows(SUPPLIER, ITEM);
        assertThat(w).containsExactlyInAnyOrder(
                new CertWindow(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)),
                new CertWindow(LocalDate.of(2026, 2, 1), LocalDate.of(2027, 2, 1)));
    }

    @Test
    void revokedCertIsExcluded() {
        HalalCertificate c = service.create(req(null, "ALL", "2026-01-01", "2027-01-01"));
        service.revoke(c.id());
        assertThat(service.activeCertWindows(SUPPLIER, ITEM)).isEmpty();
        assertThatThrownBy(() -> service.revoke(UUID.randomUUID())).isInstanceOf(NotFoundException.class);
    }

    @Test
    void itemFlagDefaultsFalseAndCanBeSet() {
        assertThat(service.isHalalRequired(ITEM)).isFalse();
        service.setHalalRequired(ITEM, true);
        assertThat(service.isHalalRequired(ITEM)).isTrue();
        assertThatThrownBy(() -> service.setHalalRequired(UUID.randomUUID(), true)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void halalFlagIsRefusedForItemsThatAreNotLotTracked() {
        assertThatThrownBy(() -> service.setHalalRequired(NOT_LOT_TRACKED, true))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("HALAL_NEEDS_LOT_TRACKING");
        service.setHalalRequired(NOT_LOT_TRACKED, false); // clearing the flag is always fine
    }
}
