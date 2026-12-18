package com.pms.compliance;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BpomMetadataCheckTest {

    private static final Instant EXPIRY = Instant.parse("2027-12-01T00:00:00Z");

    private static ReleaseRules rules(boolean bpom, String regNo, String pattern) {
        return new ReleaseRules(UUID.randomUUID(), bpom, false, regNo, pattern);
    }

    @Test
    void notBpomRequiredNeverComplains() {
        assertThat(BpomMetadataCheck.reasons(rules(false, null, "X"), null, null)).isEmpty();
    }

    @Test
    void completeMetadataPasses() {
        assertThat(BpomMetadataCheck.reasons(rules(true, "MD 123456789", "PRD-\\d{4}-\\d{3}"), "PRD-2612-001", EXPIRY)).isEmpty();
    }

    @Test
    void missingRegistrationNumberIsReported() {
        assertThat(BpomMetadataCheck.reasons(rules(true, " ", null), "L1", EXPIRY))
                .containsExactly("BPOM registration number missing");
    }

    @Test
    void batchCodeMustMatchTheWholePattern() {
        ReleaseRules r = rules(true, "MD 1", "PRD-\\d{4}-\\d{3}");
        assertThat(BpomMetadataCheck.reasons(r, "XPRD-2612-001", EXPIRY)).hasSize(1).first().asString().contains("XPRD-2612-001");
        assertThat(BpomMetadataCheck.reasons(r, "PRD-2612-0012", EXPIRY)).hasSize(1);
        assertThat(BpomMetadataCheck.reasons(r, null, EXPIRY)).hasSize(1);
    }

    @Test
    void blankPatternSkipsTheFormatCheck() {
        assertThat(BpomMetadataCheck.reasons(rules(true, "MD 1", "  "), "anything", EXPIRY)).isEmpty();
        assertThat(BpomMetadataCheck.reasons(rules(true, "MD 1", null), "anything", EXPIRY)).isEmpty();
    }

    @Test
    void missingExpiryIsReported() {
        assertThat(BpomMetadataCheck.reasons(rules(true, "MD 1", null), "L1", null)).containsExactly("expiry date missing");
    }

    @Test
    void allProblemsAreListed() {
        assertThat(BpomMetadataCheck.reasons(rules(true, null, "A+"), "B", null)).hasSize(3);
    }

    @Test
    void anUncheckablePatternBlocksInsteadOfPassing() {
        assertThat(BpomMetadataCheck.reasons(rules(true, "MD 1", "("), "LOT-1", EXPIRY))
                .hasSize(1).first().asString().contains("could not be checked");
    }
}
