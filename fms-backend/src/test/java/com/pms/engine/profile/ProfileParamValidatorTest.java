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

    @Test
    void bakingRulesAreKnown() {
        assertThatCode(() -> ProfileParamValidator.validate("BAKERS_PERCENT", Map.of("mixerMaxKg", 20))).doesNotThrowAnyException();
        assertThatCode(() -> ProfileParamValidator.validate("BAKERS_PERCENT",
                Map.of("mixerMaxKg", 20, "hydrationMinPct", 60, "hydrationMaxPct", 70))).doesNotThrowAnyException();
        assertThatCode(() -> ProfileParamValidator.validate("MOISTURE_CURVE",
                Map.of("targetLossPct", 12, "overDryMarginPct", 3, "maxRatePctPerHour", 8))).doesNotThrowAnyException();
    }

    @Test
    void bakingRulesRejectMissingOrWrongTypedParams() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("BAKERS_PERCENT", Map.of("hydrationMinPct", 60)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mixerMaxKg");
        assertThatThrownBy(() -> ProfileParamValidator.validate("BAKERS_PERCENT", Map.of("mixerMaxKg", 20, "hydrationMinPct", "sixty")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("hydrationMinPct");
        assertThatThrownBy(() -> ProfileParamValidator.validate("MOISTURE_CURVE", Map.of("targetLossPct", 12, "overDryMarginPct", 3)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxRatePctPerHour");
    }

    @Test
    void packOutRulesAreKnown() {
        assertThatCode(() -> ProfileParamValidator.validate("NET_WEIGHT",
                Map.of("labelWeightG", 500, "mavG", 15, "giveawayWarnG", 5, "maxT1SharePct", 2.5))).doesNotThrowAnyException();
        assertThatCode(() -> ProfileParamValidator.validate("MAP_GAS", Map.of("o2MaxPct", 2.0))).doesNotThrowAnyException();
        assertThatCode(() -> ProfileParamValidator.validate("MAP_GAS",
                Map.of("o2MaxPct", 2.0, "co2MinPct", 20, "co2MaxPct", 40))).doesNotThrowAnyException();
    }

    @Test
    void netWeightLimitsMustBeInRange() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("NET_WEIGHT",
                Map.of("labelWeightG", 0, "mavG", 15, "giveawayWarnG", 5, "maxT1SharePct", 2.5)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("labelWeightG");
        assertThatThrownBy(() -> ProfileParamValidator.validate("NET_WEIGHT",
                Map.of("labelWeightG", 500, "mavG", -1, "giveawayWarnG", 5, "maxT1SharePct", 2.5)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mavG");
        assertThatThrownBy(() -> ProfileParamValidator.validate("NET_WEIGHT",
                Map.of("labelWeightG", 500, "mavG", 15, "giveawayWarnG", -1, "maxT1SharePct", 2.5)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("giveawayWarnG");
        assertThatThrownBy(() -> ProfileParamValidator.validate("NET_WEIGHT", Map.of("labelWeightG", 500, "mavG", 15)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("giveawayWarnG");
    }

    @Test
    void mapGasBandMustBeCompleteAndOrdered() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("MAP_GAS", Map.of("o2MaxPct", 2.0, "co2MinPct", 20)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("co2");
        assertThatThrownBy(() -> ProfileParamValidator.validate("MAP_GAS", Map.of("o2MaxPct", 2.0, "co2MinPct", 50, "co2MaxPct", 40)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProfileParamValidator.validate("MAP_GAS", Map.of("o2MaxPct", -1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("o2MaxPct");
    }

    @Test
    void earlierRulesGetTheirMissingRangeChecks() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("BAKERS_PERCENT", Map.of("mixerMaxKg", 0)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mixerMaxKg");
        assertThatThrownBy(() -> ProfileParamValidator.validate("BAKERS_PERCENT",
                Map.of("mixerMaxKg", 20, "hydrationMinPct", 80, "hydrationMaxPct", 70)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("hydration");
        assertThatThrownBy(() -> ProfileParamValidator.validate("MOISTURE_CURVE",
                Map.of("targetLossPct", 0, "overDryMarginPct", 3, "maxRatePctPerHour", 8)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("targetLossPct");
        assertThatThrownBy(() -> ProfileParamValidator.validate("MOISTURE_CURVE",
                Map.of("targetLossPct", 12, "overDryMarginPct", -1, "maxRatePctPerHour", 8)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("overDryMarginPct");
        assertThatThrownBy(() -> ProfileParamValidator.validate("AQL_SAMPLING",
                Map.of("acceptMaxDefectPct", 4.0, "conditionalMaxDefectPct", 2.0)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void packOutProfilesMustBeItemSpecificAndQ10LowHoursNonNegative() {
        assertThatCode(() -> { if (!ProfileParamValidator.requiresItem("NET_WEIGHT")) throw new IllegalStateException(); }).doesNotThrowAnyException();
        assertThatCode(() -> { if (!ProfileParamValidator.requiresItem("MAP_GAS")) throw new IllegalStateException(); }).doesNotThrowAnyException();
        assertThatCode(() -> { if (ProfileParamValidator.requiresItem("AQL_SAMPLING")) throw new IllegalStateException(); }).doesNotThrowAnyException();
        assertThatThrownBy(() -> ProfileParamValidator.validate("Q10_SHELF_LIFE", Map.of("q10", 2, "refTempC", 4, "lowHours", -1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("lowHours");
    }

    @Test
    void staleAfterMinutesIsOptionalButMustBePositiveNumber() {
        assertThatCode(() -> ProfileParamValidator.validate("Q10_SHELF_LIFE", Map.of("q10", 2, "refTempC", 4, "lowHours", 24))).doesNotThrowAnyException();
        assertThatCode(() -> ProfileParamValidator.validate("Q10_SHELF_LIFE",
                Map.of("q10", 2, "refTempC", 4, "lowHours", 24, "staleAfterMinutes", 30))).doesNotThrowAnyException();
        assertThatThrownBy(() -> ProfileParamValidator.validate("Q10_SHELF_LIFE",
                Map.of("q10", 2, "refTempC", 4, "lowHours", 24, "staleAfterMinutes", 0)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("staleAfterMinutes");
        assertThatThrownBy(() -> ProfileParamValidator.validate("Q10_SHELF_LIFE",
                Map.of("q10", 2, "refTempC", 4, "lowHours", 24, "staleAfterMinutes", "soon")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("staleAfterMinutes");
    }

    @Test
    void staleMinutesMustBeWholeAndQ10Bounded() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("Q10_SHELF_LIFE",
                Map.of("q10", 2, "refTempC", 4, "lowHours", 24, "staleAfterMinutes", 0.5)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("staleAfterMinutes");
        assertThatThrownBy(() -> ProfileParamValidator.validate("Q10_SHELF_LIFE", Map.of("q10", 11, "refTempC", 4, "lowHours", 24)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("q10");
        assertThatCode(() -> ProfileParamValidator.validate("Q10_SHELF_LIFE", Map.of("q10", 10, "refTempC", 4, "lowHours", 24))).doesNotThrowAnyException();
    }
}
