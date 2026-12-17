package com.pms.engine.profile;

import java.util.List;
import java.util.Map;

/** Checks a profile's params have the keys its rule needs, so a typo cannot be approved and then break receiving. */
final class ProfileParamValidator {

    private static final Map<String, List<String>> NUMBERS = Map.ofEntries(
            Map.entry("HALAL_CERT_GATE", List.of("expiringSoonDays")),
            Map.entry("WATER_ACTIVITY", List.of("shelfStableBelow", "moldRiskMax")),
            Map.entry("AQL_SAMPLING", List.of("acceptMaxDefectPct", "conditionalMaxDefectPct")),
            Map.entry("Q10_SHELF_LIFE", List.of("q10", "refTempC", "lowHours")),
            Map.entry("BAKERS_PERCENT", List.of("mixerMaxKg")),
            Map.entry("MOISTURE_CURVE", List.of("targetLossPct", "overDryMarginPct", "maxRatePctPerHour")),
            Map.entry("CHANGEOVER", List.of()));
    /** Numbers that may be absent, but must be numbers when present. */
    private static final Map<String, List<String>> OPTIONAL_NUMBERS = Map.of(
            "BAKERS_PERCENT", List.of("hydrationMinPct", "hydrationMaxPct"));
    private static final Map<String, List<String>> LISTS = Map.of("CHANGEOVER", List.of("incompatible"));

    private ProfileParamValidator() { }

    static void validate(String ruleCode, Map<String, Object> params) {
        if (!NUMBERS.containsKey(ruleCode)) {
            throw new IllegalArgumentException("Unknown rule code " + ruleCode);
        }
        Map<String, Object> p = params == null ? Map.of() : params;
        for (String key : NUMBERS.get(ruleCode)) {
            if (!(p.get(key) instanceof Number)) {
                throw new IllegalArgumentException("profile param '" + key + "' is required and must be a number");
            }
        }
        for (String key : OPTIONAL_NUMBERS.getOrDefault(ruleCode, List.of())) {
            if (p.containsKey(key) && !(p.get(key) instanceof Number)) {
                throw new IllegalArgumentException("profile param '" + key + "' must be a number");
            }
        }
        for (String key : LISTS.getOrDefault(ruleCode, List.of())) {
            if (!(p.get(key) instanceof List<?>)) {
                throw new IllegalArgumentException("profile param '" + key + "' is required and must be a list");
            }
        }
    }
}
