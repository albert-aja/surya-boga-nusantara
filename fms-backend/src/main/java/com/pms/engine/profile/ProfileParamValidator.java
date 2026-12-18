package com.pms.engine.profile;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Checks a profile's params have the keys its rule needs, in range, so a typo cannot be approved and then break a run. */
final class ProfileParamValidator {

    private static final Map<String, List<String>> NUMBERS = Map.ofEntries(
            Map.entry("HALAL_CERT_GATE", List.of("expiringSoonDays")),
            Map.entry("WATER_ACTIVITY", List.of("shelfStableBelow", "moldRiskMax")),
            Map.entry("AQL_SAMPLING", List.of("acceptMaxDefectPct", "conditionalMaxDefectPct")),
            Map.entry("Q10_SHELF_LIFE", List.of("q10", "refTempC", "lowHours")),
            Map.entry("BAKERS_PERCENT", List.of("mixerMaxKg")),
            Map.entry("MOISTURE_CURVE", List.of("targetLossPct", "overDryMarginPct", "maxRatePctPerHour")),
            Map.entry("NET_WEIGHT", List.of("labelWeightG", "mavG", "giveawayWarnG", "maxT1SharePct")),
            Map.entry("MAP_GAS", List.of("o2MaxPct")),
            Map.entry("CHANGEOVER", List.of()));
    /** Numbers that may be absent, but must be numbers when present. */
    private static final Map<String, List<String>> OPTIONAL_NUMBERS = Map.of(
            "BAKERS_PERCENT", List.of("hydrationMinPct", "hydrationMaxPct"),
            "MAP_GAS", List.of("co2MinPct", "co2MaxPct"),
            "Q10_SHELF_LIFE", List.of("staleAfterMinutes"));
    private static final Map<String, List<String>> LISTS = Map.of("CHANGEOVER", List.of("incompatible"));
    /** Keys that must be strictly above zero / at least zero. */
    private static final Map<String, List<String>> POSITIVE = Map.of(
            "BAKERS_PERCENT", List.of("mixerMaxKg"),
            "MOISTURE_CURVE", List.of("targetLossPct", "maxRatePctPerHour"),
            "NET_WEIGHT", List.of("labelWeightG", "mavG"),
            "Q10_SHELF_LIFE", List.of("q10"));
    private static final Map<String, List<String>> NON_NEGATIVE = Map.of(
            "HALAL_CERT_GATE", List.of("expiringSoonDays"),
            "MOISTURE_CURVE", List.of("overDryMarginPct"),
            "NET_WEIGHT", List.of("giveawayWarnG", "maxT1SharePct"),
            "MAP_GAS", List.of("o2MaxPct"),
            "Q10_SHELF_LIFE", List.of("lowHours"));

    private ProfileParamValidator() { }

    /** Pack-out profiles describe one product (label weight, gas spec), so they must name an item. */
    static boolean requiresItem(String ruleCode) {
        return "NET_WEIGHT".equals(ruleCode) || "MAP_GAS".equals(ruleCode);
    }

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
        if ("Q10_SHELF_LIFE".equals(ruleCode)) {
            if (p.containsKey("staleAfterMinutes")
                    && (num(p, "staleAfterMinutes").signum() <= 0 || num(p, "staleAfterMinutes").stripTrailingZeros().scale() > 0)) {
                throw new IllegalArgumentException("profile param 'staleAfterMinutes' must be a whole number > 0");
            }
            if (num(p, "q10").compareTo(BigDecimal.TEN) > 0) {
                throw new IllegalArgumentException("profile param 'q10' must not exceed 10");
            }
        }
        for (String key : POSITIVE.getOrDefault(ruleCode, List.of())) {
            if (num(p, key).signum() <= 0) throw new IllegalArgumentException("profile param '" + key + "' must be > 0");
        }
        for (String key : NON_NEGATIVE.getOrDefault(ruleCode, List.of())) {
            if (num(p, key).signum() < 0) throw new IllegalArgumentException("profile param '" + key + "' must be >= 0");
        }
        pairOrdered(p, "hydrationMinPct", "hydrationMaxPct", false);
        if ("MAP_GAS".equals(ruleCode)) pairOrdered(p, "co2MinPct", "co2MaxPct", true);
        if ("AQL_SAMPLING".equals(ruleCode) && num(p, "acceptMaxDefectPct").compareTo(num(p, "conditionalMaxDefectPct")) > 0) {
            throw new IllegalArgumentException("acceptMaxDefectPct must not exceed conditionalMaxDefectPct");
        }
        if ("WATER_ACTIVITY".equals(ruleCode) && num(p, "shelfStableBelow").compareTo(num(p, "moldRiskMax")) > 0) {
            throw new IllegalArgumentException("shelfStableBelow must not exceed moldRiskMax");
        }
    }

    /** Min and max must come as a pair (when {@code together}) and min must not exceed max. */
    private static void pairOrdered(Map<String, Object> p, String minKey, String maxKey, boolean together) {
        boolean hasMin = p.get(minKey) instanceof Number, hasMax = p.get(maxKey) instanceof Number;
        if (together && hasMin != hasMax) {
            throw new IllegalArgumentException("profile params " + minKey + " and " + maxKey + " (co2 band) must be given together");
        }
        if (hasMin && hasMax && num(p, minKey).compareTo(num(p, maxKey)) > 0) {
            throw new IllegalArgumentException(minKey + " must not exceed " + maxKey + " (hydration/co2 range)");
        }
    }

    private static BigDecimal num(Map<String, Object> p, String key) {
        return new BigDecimal(p.get(key).toString());
    }
}
