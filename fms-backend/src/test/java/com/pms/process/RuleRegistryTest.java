package com.pms.process;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Modifier;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RuleRegistryTest {

    private final RuleRegistry registry = new RuleRegistry();

    @Test
    void exactlyTheNineProcessRulesAreRegistered() {
        assertThat(registry.codes()).containsExactlyInAnyOrder("PU_STERILITY", "RAPID_COOLING", "FREEZING_TIME", "FRYING_OIL", "BRINE",
                "SEASONING_RATIO", "PEARSON_STANDARDIZATION", "FERMENTATION", "CIP_VERIFY");
    }

    @Test
    void everyBindingKeyMatchesItsRuleCode() {
        for (String code : registry.codes()) assertThat(registry.find(code).orElseThrow().rule().code()).isEqualTo(code);
    }

    @Test
    void everyInputTypeIsAPublicRecordSoJacksonCanBuildIt() {
        for (String code : registry.codes()) {
            Class<?> type = registry.find(code).orElseThrow().inputType();
            assertThat(type.isRecord()).as(code).isTrue();
            assertThat(Modifier.isPublic(type.getModifiers())).as(code).isTrue();
        }
    }

    @Test
    void unknownCodesAreAbsentAndTheCodeSetIsReadOnly() {
        assertThat(registry.find("NET_WEIGHT")).isEmpty();
        Set<String> codes = registry.codes();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> codes.add("X")).isInstanceOf(UnsupportedOperationException.class);
    }
}
