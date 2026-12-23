package com.sbn.trace;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.trace.LotChecks.CheckRow;
import com.sbn.trace.LotChecks.FlagView;
import com.sbn.trace.LotChecks.OpenFlag;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LotChecksUnitTest {

    private static final Instant T0 = Instant.parse("2026-12-18T10:00:00Z");

    private static CheckRow row(UUID id, String rule, String subjectType, UUID subject, int minute, FlagView... flags) {
        return new CheckRow(id, rule, subjectType, subject, 1, T0.plusSeconds(minute * 60L), T0.plusSeconds(minute * 60L), null, null, List.of(flags));
    }

    @Test
    void latestRunPerRuleAndSubjectWins() {
        UUID lot = UUID.randomUUID();
        var older = row(UUID.randomUUID(), "BRINE", "LOT", lot, 0, new FlagView("UNDER_SALTED_SPOILAGE_RISK", "BLOCK"));
        var newer = row(UUID.randomUUID(), "BRINE", "LOT", lot, 5);
        assertThat(LotChecks.openFlags(List.of(older, newer))).isEmpty();
        assertThat(LotChecks.openFlags(List.of(newer, older))).isEmpty();
    }

    @Test
    void sameRuleOnDifferentSubjectsBothCountBlockFirst() {
        UUID lot = UUID.randomUUID(), wo = UUID.randomUUID();
        var warn = row(UUID.randomUUID(), "BRINE", "WORK_ORDER", wo, 1, new FlagView("NITRITE_LIMIT_EXCEEDED", "WARN"));
        var block = row(UUID.randomUUID(), "BRINE", "LOT", lot, 2, new FlagView("UNDER_SALTED_SPOILAGE_RISK", "BLOCK"));
        List<OpenFlag> open = LotChecks.openFlags(List.of(warn, block));
        assertThat(open).extracting(OpenFlag::code).containsExactly("UNDER_SALTED_SPOILAGE_RISK", "NITRITE_LIMIT_EXCEEDED");
        assertThat(open.get(0).ruleCode()).isEqualTo("BRINE");
        assertThat(open.get(0).traceId()).isEqualTo(block.traceId());
        assertThat(open.get(0).subjectType()).isEqualTo("LOT");
    }

    @Test
    void mergeOrdersNewestFirstDedupesAndCutsToLimit() {
        UUID s = UUID.randomUUID();
        var a1 = row(UUID.randomUUID(), "R", "LOT", s, 1);
        var a2 = row(UUID.randomUUID(), "R", "LOT", s, 4);
        var b1 = row(UUID.randomUUID(), "R", "WORK_ORDER", s, 2);
        var b2 = row(UUID.randomUUID(), "R", "WORK_ORDER", s, 5);
        var c1 = row(UUID.randomUUID(), "R", "RECEIPT_LINE", s, 3);
        var c2 = row(a1.traceId(), "R", "LOT", s, 1);
        List<CheckRow> merged = LotChecks.merge(List.of(List.of(a2, a1), List.of(b2, b1), List.of(c1, c2)), 4);
        assertThat(merged).extracting(CheckRow::traceId).containsExactly(b2.traceId(), a2.traceId(), c1.traceId(), b1.traceId());
    }

    @Test
    void emptyInputGivesEmptyOutput() {
        assertThat(LotChecks.merge(List.of(), 10)).isEmpty();
        assertThat(LotChecks.merge(List.of(List.of()), 10)).isEmpty();
        assertThat(LotChecks.openFlags(List.of())).isEmpty();
    }
}
