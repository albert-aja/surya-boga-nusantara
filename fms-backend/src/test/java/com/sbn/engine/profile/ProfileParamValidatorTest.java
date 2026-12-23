package com.sbn.engine.profile;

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

    private static Map<String, Object> with(Map<String, Object> base, String key, Object value) {
        Map<String, Object> m = new java.util.HashMap<>(base);
        if (value == null) m.remove(key); else m.put(key, value);
        return m;
    }

    private static final Map<String, Map<String, Object>> VALID = Map.ofEntries(
            Map.entry("PU_STERILITY", Map.of("refTempC", 60, "zC", 10, "targetPu", 100)),
            Map.entry("RAPID_COOLING", Map.of("hotC", 60, "midC", 21, "coldC", 5, "stage1MaxMinutes", 120, "stage2MaxMinutes", 240)),
            Map.entry("FREEZING_TIME", Map.of("freezingPointC", -1, "targetCoreC", -18, "densityKgM3", 1000, "latentHeatJPerKg", 250000,
                    "conductivityWPerMK", 1.1, "filmCoeffWPerM2K", 20, "shapeP", 0.5, "shapeR", 0.125, "slowFactor", 1.25)),
            Map.entry("FRYING_OIL", Map.of("tpmFilterPct", 18, "tpmDiscardPct", 24, "ffaFilterPct", 1.5, "ffaDiscardPct", 2.5)),
            Map.entry("BRINE", Map.of("saltMinPct", 2.0)),
            Map.entry("SEASONING_RATIO", Map.of("minGPerKg", 8, "maxGPerKg", 12, "clumpingGPerKg", 15)),
            Map.entry("PEARSON_STANDARDIZATION", Map.of()),
            Map.entry("FERMENTATION", Map.of("targetTempC", 30, "tempToleranceC", 2, "lagHours", 6, "activeBrixDropPerHour", 0.2, "targetPh", 4.4,
                    "overAcidPh", 3.6, "harvestStartHours", 48, "harvestEndHours", 96, "anomalyBrixRise", 0.3, "anomalyPhRise", 0.2)),
            Map.entry("CIP_VERIFY", Map.ofEntries(Map.entry("washMinMinutes", 10), Map.entry("rinseMinMinutes", 5), Map.entry("sanitizeMinMinutes", 5),
                    Map.entry("washMinTempC", 60), Map.entry("sanitizeMinTempC", 80), Map.entry("washConcMinPct", 0.5), Map.entry("washConcMaxPct", 2.0),
                    Map.entry("sanitizeConcMinPct", 0.01), Map.entry("sanitizeConcMaxPct", 0.02), Map.entry("minFlowLpm", 20))));

    @Test
    void everyProcessRuleHasAValidExampleThatPasses() {
        VALID.forEach((code, params) -> assertThatCode(() -> ProfileParamValidator.validate(code, params)).as(code).doesNotThrowAnyException());
        assertThatCode(() -> ProfileParamValidator.validate("PU_STERILITY", with(VALID.get("PU_STERILITY"), "maxPu", 150))).doesNotThrowAnyException();
        assertThatCode(() -> ProfileParamValidator.validate("FRYING_OIL", with(with(VALID.get("FRYING_OIL"), "maxHours", 40), "maxBatches", 30))).doesNotThrowAnyException();
        assertThatCode(() -> ProfileParamValidator.validate("BRINE", with(VALID.get("BRINE"), "nitriteMaxPpm", 150))).doesNotThrowAnyException();
    }

    @Test
    void everyRequiredKeyOfEveryProcessRuleIsNamedWhenMissing() {
        VALID.forEach((code, params) -> params.keySet().forEach(key ->
                assertThatThrownBy(() -> ProfileParamValidator.validate(code, with(params, key, null)))
                        .as(code + "/" + key).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(key)));
    }

    @Test
    void wrongTypedValuesAreRejected() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("BRINE", Map.of("saltMinPct", "two"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProfileParamValidator.validate("BRINE", with(VALID.get("BRINE"), "nitriteMaxPpm", "lots")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("nitriteMaxPpm");
        assertThatThrownBy(() -> ProfileParamValidator.validate("FRYING_OIL", with(VALID.get("FRYING_OIL"), "maxHours", "forty")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxHours");
    }

    @Test
    void positiveAndNonNegativeRangesAreEnforcedForProcessRules() {
        for (String key : java.util.List.of("zC", "targetPu")) {
            assertThatThrownBy(() -> ProfileParamValidator.validate("PU_STERILITY", with(VALID.get("PU_STERILITY"), key, 0)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(key);
        }
        for (String key : java.util.List.of("stage1MaxMinutes", "stage2MaxMinutes")) {
            assertThatThrownBy(() -> ProfileParamValidator.validate("RAPID_COOLING", with(VALID.get("RAPID_COOLING"), key, 0)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(key);
        }
        for (String key : java.util.List.of("densityKgM3", "latentHeatJPerKg", "conductivityWPerMK", "filmCoeffWPerM2K", "shapeP", "shapeR")) {
            assertThatThrownBy(() -> ProfileParamValidator.validate("FREEZING_TIME", with(VALID.get("FREEZING_TIME"), key, 0)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(key);
        }
        assertThatThrownBy(() -> ProfileParamValidator.validate("FREEZING_TIME", with(VALID.get("FREEZING_TIME"), "slowFactor", 0.9)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("slowFactor");
        assertThatThrownBy(() -> ProfileParamValidator.validate("FERMENTATION", with(VALID.get("FERMENTATION"), "activeBrixDropPerHour", 0)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("activeBrixDropPerHour");
        for (String key : java.util.List.of("tempToleranceC", "lagHours", "harvestStartHours", "anomalyBrixRise", "anomalyPhRise")) {
            assertThatThrownBy(() -> ProfileParamValidator.validate("FERMENTATION", with(VALID.get("FERMENTATION"), key, -1)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(key);
        }
        for (String key : java.util.List.of("tpmFilterPct", "ffaFilterPct")) {
            assertThatThrownBy(() -> ProfileParamValidator.validate("FRYING_OIL", with(VALID.get("FRYING_OIL"), key, -1)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(key);
        }
        assertThatThrownBy(() -> ProfileParamValidator.validate("BRINE", Map.of("saltMinPct", -1))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("saltMinPct");
        assertThatThrownBy(() -> ProfileParamValidator.validate("CIP_VERIFY", with(VALID.get("CIP_VERIFY"), "minFlowLpm", -1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("minFlowLpm");
    }

    @Test
    void orderingRulesAreEnforcedForProcessRules() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("PU_STERILITY", with(VALID.get("PU_STERILITY"), "maxPu", 50)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxPu");
        assertThatThrownBy(() -> ProfileParamValidator.validate("RAPID_COOLING", with(VALID.get("RAPID_COOLING"), "midC", 60)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("midC");
        assertThatThrownBy(() -> ProfileParamValidator.validate("RAPID_COOLING", with(VALID.get("RAPID_COOLING"), "coldC", 21)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("coldC");
        assertThatThrownBy(() -> ProfileParamValidator.validate("FRYING_OIL", with(VALID.get("FRYING_OIL"), "tpmFilterPct", 30)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tpmFilterPct");
        assertThatThrownBy(() -> ProfileParamValidator.validate("FRYING_OIL", with(VALID.get("FRYING_OIL"), "ffaFilterPct", 3)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ffaFilterPct");
        assertThatThrownBy(() -> ProfileParamValidator.validate("SEASONING_RATIO", with(VALID.get("SEASONING_RATIO"), "minGPerKg", 13)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("minGPerKg");
        assertThatThrownBy(() -> ProfileParamValidator.validate("SEASONING_RATIO", with(VALID.get("SEASONING_RATIO"), "maxGPerKg", 16)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxGPerKg");
        assertThatThrownBy(() -> ProfileParamValidator.validate("FERMENTATION", with(VALID.get("FERMENTATION"), "overAcidPh", 4.4)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("overAcidPh");
        assertThatThrownBy(() -> ProfileParamValidator.validate("FERMENTATION", with(VALID.get("FERMENTATION"), "harvestStartHours", 100)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("harvestStartHours");
        assertThatThrownBy(() -> ProfileParamValidator.validate("CIP_VERIFY", with(VALID.get("CIP_VERIFY"), "washConcMinPct", 3)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("washConcMinPct");
        assertThatThrownBy(() -> ProfileParamValidator.validate("CIP_VERIFY", with(VALID.get("CIP_VERIFY"), "sanitizeConcMinPct", 0.5)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("sanitizeConcMinPct");
    }

    @Test
    void optionalLimitsMustNotBeNegative() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("FRYING_OIL", with(VALID.get("FRYING_OIL"), "maxHours", -1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxHours");
        assertThatThrownBy(() -> ProfileParamValidator.validate("FRYING_OIL", with(VALID.get("FRYING_OIL"), "maxBatches", -1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxBatches");
        assertThatThrownBy(() -> ProfileParamValidator.validate("BRINE", with(VALID.get("BRINE"), "nitriteMaxPpm", -1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("nitriteMaxPpm");
    }

    @Test
    void changeoverPairsMustBeTwoTagLists() {
        assertThatCode(() -> ProfileParamValidator.validate("CHANGEOVER",
                Map.of("incompatible", List.of(List.of("MILK", "NUTS")), "wetCleanRequiredTags", List.of("MILK")))).doesNotThrowAnyException();
        assertThatThrownBy(() -> ProfileParamValidator.validate("CHANGEOVER", Map.of("incompatible", List.of("MILK", "NUTS"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("profile param 'incompatible' must be a list of [prevTag, nextTag] pairs");
        assertThatThrownBy(() -> ProfileParamValidator.validate("CHANGEOVER", Map.of("incompatible", List.of(List.of("MILK")))))
                .hasMessage("profile param 'incompatible' must be a list of [prevTag, nextTag] pairs");
    }

    @Test
    void optionalListMustBeAListWhenGiven() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("CHANGEOVER", Map.of("incompatible", List.of(), "wetCleanRequiredTags", "MILK")))
                .hasMessage("profile param 'wetCleanRequiredTags' must be a list");
    }

    @Test
    void moistureMaxMustNotBeNegative() {
        assertThatThrownBy(() -> ProfileParamValidator.validate("WATER_ACTIVITY",
                Map.of("shelfStableBelow", 0.6, "moldRiskMax", 0.85, "moistureMaxPct", -1)))
                .hasMessage("profile param 'moistureMaxPct' must be >= 0");
    }
}
