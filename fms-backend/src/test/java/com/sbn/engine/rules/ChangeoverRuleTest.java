package com.sbn.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.core.RuleResult;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ChangeoverRuleTest {

    private final ChangeoverRule rule = new ChangeoverRule();

    private static Map<String, Object> params(List<List<String>> incompatible, List<String> wetClean) {
        return Map.of("incompatible", incompatible, "wetCleanRequiredTags", wetClean);
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsChangeover() {
        assertThat(rule.code()).isEqualTo("CHANGEOVER");
    }

    @Test
    void incompatiblePairBlocks() {
        RuleResult r = rule.evaluate(new ChangeoverInput(Set.of("PEANUT"), Set.of("WHEAT"), false),
                params(List.of(List.of("PEANUT", "WHEAT")), List.of("PEANUT")));
        assertThat(codes(r)).containsExactly("ALLERGEN_CHANGEOVER_BLOCK");
    }

    @Test
    void incompatiblePairStillBlocksAfterWetClean() {
        RuleResult r = rule.evaluate(new ChangeoverInput(Set.of("PEANUT"), Set.of("WHEAT"), true),
                params(List.of(List.of("PEANUT", "WHEAT")), List.of("PEANUT")));
        assertThat(codes(r)).containsExactly("ALLERGEN_CHANGEOVER_BLOCK");
    }

    @Test
    void wetCleanRequiredWhenNotDone() {
        RuleResult r = rule.evaluate(new ChangeoverInput(Set.of("PEANUT"), Set.of("WHEAT"), false),
                params(List.of(), List.of("PEANUT")));
        assertThat(codes(r)).containsExactly("WET_CLEAN_REQUIRED");
    }

    @Test
    void wetCleanDoneIsOptimal() {
        RuleResult r = rule.evaluate(new ChangeoverInput(Set.of("PEANUT"), Set.of("WHEAT"), true),
                params(List.of(), List.of("PEANUT")));
        assertThat(codes(r)).containsExactly("SEQUENCE_OPTIMAL");
    }

    @Test
    void emptyPreviousIsOptimal() {
        RuleResult r = rule.evaluate(new ChangeoverInput(Set.of(), Set.of("SOY"), false),
                params(List.of(List.of("PEANUT", "WHEAT")), List.of("PEANUT")));
        assertThat(codes(r)).containsExactly("SEQUENCE_OPTIMAL");
    }

    @Test
    void nullSetsAreRejected() {
        assertThatThrownBy(() -> rule.evaluate(new ChangeoverInput(null, Set.of("SOY"), false), params(List.of(), List.of())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new ChangeoverInput(Set.of("SOY"), null, false), params(List.of(), List.of())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void missingIncompatibleParamIsRejectedNotTreatedAsSafe() {
        assertThatThrownBy(() -> rule.evaluate(new ChangeoverInput(Set.of("PEANUT"), Set.of("WHEAT"), false),
                Map.of("wetCleanRequiredTags", List.of("PEANUT"))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("incompatible");
    }

    @Test
    void explicitEmptyIncompatibleListIsAllowed() {
        RuleResult r = rule.evaluate(new ChangeoverInput(Set.of(), Set.of("SOY"), false),
                Map.of("incompatible", List.of()));
        assertThat(codes(r)).containsExactly("SEQUENCE_OPTIMAL");
    }
}
