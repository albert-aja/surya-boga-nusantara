package com.sbn.engine.profile;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The params each rule's profile takes: key, type, whether required, and simple bounds.
 * {@link ProfileParamValidator} checks profiles against this, and the web draws profile forms from it, so the two cannot drift.
 * Cross-field limits (min below max and the like) stay in the validator.
 */
public final class RuleParamCatalog {

    /** PAIR_LIST is a list of two-item lists, such as [prevTag, nextTag]. */
    public enum FieldType { NUMBER, LIST, PAIR_LIST }

    public enum Bound { NONE, POSITIVE, NON_NEGATIVE }

    /** One profile param. {@code max} is null when there is no upper limit. */
    public record ParamField(String key, FieldType type, boolean required, Bound bound, BigDecimal max, boolean wholeNumber) { }

    private static final Map<String, List<ParamField>> FIELDS = new LinkedHashMap<>();

    static {
        rule("HALAL_CERT_GATE", nn("expiringSoonDays"));
        rule("WATER_ACTIVITY", num("shelfStableBelow"), num("moldRiskMax"), optNn("moistureMaxPct"));
        rule("AQL_SAMPLING", num("acceptMaxDefectPct"), num("conditionalMaxDefectPct"));
        rule("Q10_SHELF_LIFE", new ParamField("q10", FieldType.NUMBER, true, Bound.POSITIVE, BigDecimal.TEN, false), num("refTempC"),
                nn("lowHours"), new ParamField("staleAfterMinutes", FieldType.NUMBER, false, Bound.POSITIVE, null, true));
        rule("BAKERS_PERCENT", pos("mixerMaxKg"), opt("hydrationMinPct"), opt("hydrationMaxPct"));
        rule("MOISTURE_CURVE", pos("targetLossPct"), nn("overDryMarginPct"), pos("maxRatePctPerHour"));
        rule("NET_WEIGHT", pos("labelWeightG"), pos("mavG"), nn("giveawayWarnG"), nn("maxT1SharePct"));
        rule("MAP_GAS", nn("o2MaxPct"), opt("co2MinPct"), opt("co2MaxPct"));
        rule("PACKAGING_MATCH");
        rule("PU_STERILITY", num("refTempC"), pos("zC"), pos("targetPu"), opt("maxPu"));
        rule("RAPID_COOLING", num("hotC"), num("midC"), num("coldC"), pos("stage1MaxMinutes"), pos("stage2MaxMinutes"));
        rule("FREEZING_TIME", num("freezingPointC"), num("targetCoreC"), pos("densityKgM3"), pos("latentHeatJPerKg"),
                pos("conductivityWPerMK"), pos("filmCoeffWPerM2K"), pos("shapeP"), pos("shapeR"), num("slowFactor"));
        rule("FRYING_OIL", nn("tpmFilterPct"), nn("tpmDiscardPct"), nn("ffaFilterPct"), nn("ffaDiscardPct"), optNn("maxHours"),
                optNn("maxBatches"));
        rule("ALLOCATION_SHELF_LIFE", nn("minRemainingDays"));
        rule("BRINE", nn("saltMinPct"), optNn("nitriteMaxPpm"));
        rule("SEASONING_RATIO", nn("minGPerKg"), nn("maxGPerKg"), nn("clumpingGPerKg"));
        rule("PEARSON_STANDARDIZATION");
        rule("FERMENTATION", num("targetTempC"), nn("tempToleranceC"), nn("lagHours"), pos("activeBrixDropPerHour"), num("targetPh"),
                num("overAcidPh"), nn("harvestStartHours"), nn("harvestEndHours"), nn("anomalyBrixRise"), nn("anomalyPhRise"));
        rule("CIP_VERIFY", nn("washMinMinutes"), nn("rinseMinMinutes"), nn("sanitizeMinMinutes"), num("washMinTempC"),
                num("sanitizeMinTempC"), nn("washConcMinPct"), nn("washConcMaxPct"), nn("sanitizeConcMinPct"), nn("sanitizeConcMaxPct"),
                nn("minFlowLpm"));
        rule("CHANGEOVER", new ParamField("incompatible", FieldType.PAIR_LIST, true, Bound.NONE, null, false),
                new ParamField("wetCleanRequiredTags", FieldType.LIST, false, Bound.NONE, null, false));
    }

    private RuleParamCatalog() { }

    public static Set<String> ruleCodes() {
        return Collections.unmodifiableSet(FIELDS.keySet());
    }

    public static List<ParamField> fields(String ruleCode) {
        List<ParamField> f = ruleCode == null ? null : FIELDS.get(ruleCode);
        if (f == null) throw new IllegalArgumentException("Unknown rule code " + ruleCode);
        return f;
    }

    /** Pack-out profiles describe one product (label weight, gas spec), so they must name an item. */
    public static boolean requiresItem(String ruleCode) {
        return "NET_WEIGHT".equals(ruleCode) || "MAP_GAS".equals(ruleCode);
    }

    private static void rule(String code, ParamField... fields) {
        FIELDS.put(code, List.copyOf(new ArrayList<>(List.of(fields))));
    }

    private static ParamField num(String key) { return new ParamField(key, FieldType.NUMBER, true, Bound.NONE, null, false); }

    private static ParamField pos(String key) { return new ParamField(key, FieldType.NUMBER, true, Bound.POSITIVE, null, false); }

    private static ParamField nn(String key) { return new ParamField(key, FieldType.NUMBER, true, Bound.NON_NEGATIVE, null, false); }

    private static ParamField opt(String key) { return new ParamField(key, FieldType.NUMBER, false, Bound.NONE, null, false); }

    private static ParamField optNn(String key) { return new ParamField(key, FieldType.NUMBER, false, Bound.NON_NEGATIVE, null, false); }
}
