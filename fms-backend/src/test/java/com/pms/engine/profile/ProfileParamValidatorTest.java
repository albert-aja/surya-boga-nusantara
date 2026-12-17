package com.pms.engine.profile;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProfileParamValidatorTest {

    @Test
    void validParamsPass() {
        assertThatCode(() -> ProfileParamValidator.validate("HALAL_CERT_GATE", Map.of("expiringSoonDays", 30))).doesNotThrowAnyException();
        assertThatCode(() -> ProfileParamValidator.validate("WATER_ACTIVITY", Map.of("shelfStableBelow", 0.6, "moldRiskMax", 0.85))).doesNotThrowAnyException();
        assertThatCode(() -> ProfileParamValidator.validate("AQL_SAMPLING", Map.of("acceptMaxDefectPct", 2.0, "conditionalMaxDefectPct", 4.0))).doesNotThrowAnyException();
        assertThatCode(() -> ProfileParamValidator.validate("CHANGEOVER", Map.of("incompatible", List.of()))).doesNotThrowAnyException();
    }

    @Test
    void typoInAKeyNamesTheMissingKey() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("HALAL_CERT_GATE", Map.of("expiringSoonDay", 30)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("expiringSoonDays");
    }

    @Test
    void nonNumericValueIsRejected() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("HALAL_CERT_GATE", Map.of("expiringSoonDays", "thirty")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unknownRuleCodeIsRejected() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("NO_SUCH_RULE", Map.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("NO_SUCH_RULE");
    }
}
