package com.sbn.compliance;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BpomMetadataCheckTest {

    private static final Instant EXPIRY = Instant.parse("2027-12-01T00:00:00Z");

    private static ReleaseRules rules(boolean bpom, String regNo, String pattern) {
        return new ReleaseRules(UUID.randomUUID(), bpom, false, regNo, pattern);
    }

    @Test
    void notBpomRequiredNeverComplains() {
        assertThat(BpomMetadataCheck.reasons(rules(false, null, "X"), null, null, MFG)).isEmpty();
    }

    @Test
    void completeMetadataPasses() {
        assertThat(BpomMetadataCheck.reasons(rules(true, "MD 123456789", "PRD-\\d{4}-\\d{3}"), "PRD-2612-001", EXPIRY, MFG)).isEmpty();
    }

    @Test
    void missingRegistrationNumberIsReported() {
        assertThat(BpomMetadataCheck.reasons(rules(true, " ", null), "L1", EXPIRY, MFG))
                .containsExactly("BPOM registration number missing");
    }

    @Test
    void batchCodeMustMatchTheWholePattern() {
        ReleaseRules r = rules(true, "MD 1", "PRD-\\d{4}-\\d{3}");
        assertThat(BpomMetadataCheck.reasons(r, "XPRD-2612-001", EXPIRY, MFG)).hasSize(1).first().asString().contains("XPRD-2612-001");
        assertThat(BpomMetadataCheck.reasons(r, "PRD-2612-0012", EXPIRY, MFG)).hasSize(1);
        assertThat(BpomMetadataCheck.reasons(r, null, EXPIRY, MFG)).hasSize(1);
    }

    @Test
    void blankPatternSkipsTheFormatCheck() {
        assertThat(BpomMetadataCheck.reasons(rules(true, "MD 1", "  "), "anything", EXPIRY, MFG)).isEmpty();
        assertThat(BpomMetadataCheck.reasons(rules(true, "MD 1", null), "anything", EXPIRY, MFG)).isEmpty();
    }

    @Test
    void missingExpiryIsReported() {
        assertThat(BpomMetadataCheck.reasons(rules(true, "MD 1", null), "L1", null, MFG)).containsExactly("expiry date missing");
    }

    @Test
    void allProblemsAreListed() {
        assertThat(BpomMetadataCheck.reasons(rules(true, null, "A+"), "B", null, MFG)).hasSize(3);
    }

    @Test
    void anUncheckablePatternBlocksInsteadOfPassing() {
        assertThat(BpomMetadataCheck.reasons(rules(true, "MD 1", "("), "LOT-1", EXPIRY, MFG))
                .hasSize(1).first().asString().contains("could not be checked");
    }

    private static final Instant MFG = Instant.parse("2026-12-01T08:00:00Z");

    @Test
    void productionDateIsRequiredAndMustFallInsideTheRegistration() {
        ReleaseRules r = new ReleaseRules(UUID.randomUUID(), true, false, "MD 1", null,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 11, 30));
        assertThat(BpomMetadataCheck.reasons(r, "L1", EXPIRY, null)).containsExactly("production date missing");
        assertThat(BpomMetadataCheck.reasons(r, "L1", EXPIRY, MFG))
                .containsExactly("registration MD 1 was not valid on the production date 2026-12-01");
        assertThat(BpomMetadataCheck.reasons(r, "L1", EXPIRY, Instant.parse("2026-11-30T23:00:00Z"))).isEmpty();
        assertThat(BpomMetadataCheck.reasons(r, "L1", EXPIRY, Instant.parse("2025-12-31T00:00:00Z"))).hasSize(1);
    }
}
