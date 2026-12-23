package com.sbn.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.core.RuleResult;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HalalCertRuleTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);
    private final HalalCertRule rule = new HalalCertRule();
    private final Map<String, Object> params = Map.of("expiringSoonDays", 30);

    private static CertWindow cert(String from, String to) {
        return new CertWindow(LocalDate.parse(from), LocalDate.parse(to));
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsHalalCertGate() {
        assertThat(rule.code()).isEqualTo("HALAL_CERT_GATE");
    }

    @Test
    void noCertsIsMissing() {
        assertThat(codes(rule.evaluate(new HalalCertInput(TODAY, List.of()), params))).containsExactly("HALAL_CERT_MISSING");
    }

    @Test
    void expiredCertIsExpired() {
        RuleResult r = rule.evaluate(new HalalCertInput(TODAY, List.of(cert("2026-01-01", "2026-06-30"))), params);
        assertThat(codes(r)).containsExactly("HALAL_CERT_EXPIRED");
    }

    @Test
    void notYetValidCertIsExpired() {
        RuleResult r = rule.evaluate(new HalalCertInput(TODAY, List.of(cert("2026-12-18", "2027-12-31"))), params);
        assertThat(codes(r)).containsExactly("HALAL_CERT_EXPIRED");
    }

    @Test
    void validCertGivesValidAndDaysToExpiry() {
        RuleResult r = rule.evaluate(new HalalCertInput(TODAY, List.of(cert("2026-01-01", "2027-12-31"))), params);
        assertThat(codes(r)).containsExactly("HALAL_CERT_VALID");
        assertThat(r.metrics().get("daysToExpiry")).isEqualByComparingTo("379");
    }

    @Test
    void expiringSoonRaisesWarningAlongsideValid() {
        RuleResult r = rule.evaluate(new HalalCertInput(TODAY, List.of(cert("2026-01-01", "2027-01-10"))), params);
        assertThat(codes(r)).containsExactlyInAnyOrder("HALAL_CERT_VALID", "HALAL_CERT_EXPIRING_SOON");
    }

    @Test
    void validToEqualToDateIsStillValid() {
        RuleResult r = rule.evaluate(new HalalCertInput(TODAY, List.of(cert("2026-01-01", "2026-12-17"))), params);
        assertThat(codes(r)).contains("HALAL_CERT_VALID");
    }

    @Test
    void oneValidAmongExpiredIsValid() {
        RuleResult r = rule.evaluate(new HalalCertInput(TODAY,
                List.of(cert("2025-01-01", "2025-12-31"), cert("2026-01-01", "2027-12-31"))), params);
        assertThat(codes(r)).containsExactly("HALAL_CERT_VALID");
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(new HalalCertInput(null, List.of()), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new HalalCertInput(TODAY, null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new HalalCertInput(TODAY, List.of(cert("2026-06-01", "2026-01-01"))), params))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new HalalCertInput(TODAY, List.of()), Map.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("expiringSoonDays");
    }
}
