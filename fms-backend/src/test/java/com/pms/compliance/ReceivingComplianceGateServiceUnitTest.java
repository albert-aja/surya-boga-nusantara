package com.pms.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.RuleRunner;
import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProcessProfileService;
import com.pms.engine.profile.ProfileTestSupport;
import com.pms.engine.trace.CalculationTrace;
import com.pms.item.ItemInfo;
import com.pms.item.ItemQuery;
import com.pms.platform.compliance.ComplianceDecision;
import com.pms.platform.web.BusinessRuleException;
import com.pms.support.InMemoryProfileRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ReceivingComplianceGateServiceUnitTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-17T03:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);
    private static final UUID FACTORY = UUID.randomUUID(), SUPPLIER = UUID.randomUUID(), ITEM = UUID.randomUUID(), LINE = UUID.randomUUID();

    private final HalalCertificateServiceUnitTest.MemStore store = new HalalCertificateServiceUnitTest.MemStore();
    private final ItemQuery items = new ItemQuery() {
        public Optional<ItemInfo> find(UUID id) { return Optional.of(new ItemInfo(id, "FLOUR", "Flour", "KG", true, false, 365, true, "RAW_MATERIAL")); }
        public Optional<CategoryInfo> findCategory(UUID id) { return Optional.empty(); }
        public boolean isActiveInFactory(UUID itemId, UUID factoryId) { return true; }
        public List<ReorderTarget> activeReorderTargets() { return List.of(); }
    };
    private final HalalCertificateService certs = new HalalCertificateService(store, items);
    private final InMemoryProfileRepository profileRepo = new InMemoryProfileRepository();
    private final ProcessProfileService profiles = new ProcessProfileService(profileRepo, CLOCK);
    private final List<CalculationTrace> traces = new ArrayList<>();
    private final RuleRunner runner = new RuleRunner(profiles, traces::add, CLOCK, JsonMapper.builder().build());
    private final MemHoldStore holdStore = new MemHoldStore();
    private final ReceivingComplianceGateService gate = new ReceivingComplianceGateService(
            certs, profiles, runner, new LotHoldService(holdStore), JsonMapper.builder().build(), CLOCK);

    @BeforeEach
    void profile() {
        ProcessProfile p = profiles.create(FACTORY, "HALAL_CERT_GATE", null, LocalDate.of(2026, 1, 1), Map.of("expiringSoonDays", 30));
        ProfileTestSupport.activate(profiles, p.getId());
    }

    private void cert(String from, String to) {
        store.insertCert(new HalalCertificate(UUID.randomUUID(), SUPPLIER, null, "C" + store.certs.size(), "LPPOM",
                LocalDate.parse(from), LocalDate.parse(to), "ACTIVE"));
    }

    @Test
    void itemNotHalalRequiredIsOkWithNoTrace() {
        ComplianceDecision d = gate.check(FACTORY, ITEM, SUPPLIER, LINE, TODAY);
        assertThat(d.blocked()).isFalse();
        assertThat(d.flagCodes()).isEmpty();
        assertThat(traces).isEmpty();
    }

    @Test
    void requiredWithNoCertIsBlockedWithTrace() {
        certs.setHalalRequired(ITEM, true);
        ComplianceDecision d = gate.check(FACTORY, ITEM, SUPPLIER, LINE, TODAY);
        assertThat(d.blocked()).isTrue();
        assertThat(d.flagCodes()).containsExactly("HALAL_CERT_MISSING");
        assertThat(traces).hasSize(1);
        assertThat(d.traceId()).isEqualTo(traces.get(0).getId());
    }

    @Test
    void expiredCertIsBlocked() {
        certs.setHalalRequired(ITEM, true);
        cert("2025-01-01", "2026-06-30");
        assertThat(gate.check(FACTORY, ITEM, SUPPLIER, LINE, TODAY).flagCodes()).containsExactly("HALAL_CERT_EXPIRED");
    }

    @Test
    void validCertPasses() {
        certs.setHalalRequired(ITEM, true);
        cert("2026-01-01", "2028-01-01");
        ComplianceDecision d = gate.check(FACTORY, ITEM, SUPPLIER, LINE, TODAY);
        assertThat(d.blocked()).isFalse();
        assertThat(d.flagCodes()).containsExactly("HALAL_CERT_VALID");
    }

    @Test
    void expiringSoonPassesButIsFlagged() {
        certs.setHalalRequired(ITEM, true);
        cert("2026-01-01", "2027-01-10");
        ComplianceDecision d = gate.check(FACTORY, ITEM, SUPPLIER, LINE, TODAY);
        assertThat(d.blocked()).isFalse();
        assertThat(d.flagCodes()).contains("HALAL_CERT_EXPIRING_SOON");
    }

    @Test
    void missingProfileFailsLoudly() {
        UUID otherFactory = UUID.randomUUID();
        certs.setHalalRequired(ITEM, true);
        assertThatThrownBy(() -> gate.check(otherFactory, ITEM, SUPPLIER, LINE, TODAY))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("HALAL_PROFILE_MISSING");
    }

    @Test
    void openHoldStoresAHoldForABlockedDecision() {
        certs.setHalalRequired(ITEM, true);
        ComplianceDecision d = gate.check(FACTORY, ITEM, SUPPLIER, LINE, TODAY);
        UUID lot = UUID.randomUUID();
        gate.openHold(FACTORY, lot, LINE, d);
        assertThat(holdStore.findByLot(lot)).isPresent();
    }

    @Test
    void badProfileParamsGiveACoded422NotAnUncheckedError() {
        UUID otherFactory = UUID.randomUUID();
        ProcessProfile bad = profiles.create(otherFactory, "HALAL_CERT_GATE", null, LocalDate.of(2026, 1, 1), Map.of("expiringSoonDay", 30));
        ProfileTestSupport.activate(profiles, bad.getId());
        certs.setHalalRequired(ITEM, true);
        assertThatThrownBy(() -> gate.check(otherFactory, ITEM, SUPPLIER, LINE, TODAY))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("PROFILE_PARAMS_INVALID");
    }
}
