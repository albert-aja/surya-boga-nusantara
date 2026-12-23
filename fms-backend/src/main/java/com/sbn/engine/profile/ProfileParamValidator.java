package com.sbn.engine.profile;

import com.sbn.engine.profile.RuleParamCatalog.Bound;
import com.sbn.engine.profile.RuleParamCatalog.FieldType;
import com.sbn.engine.profile.RuleParamCatalog.ParamField;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Checks a profile's params have the keys its rule needs, in range, so a typo cannot be approved and then break a run. */
final class ProfileParamValidator {

    private ProfileParamValidator() { }

    /** Pack-out profiles describe one product (label weight, gas spec), so they must name an item. */
    static boolean requiresItem(String ruleCode) {
        return RuleParamCatalog.requiresItem(ruleCode);
    }

    static void validate(String ruleCode, Map<String, Object> params) {
        List<ParamField> fields = RuleParamCatalog.fields(ruleCode);
        Map<String, Object> p = params == null ? Map.of() : params;
        for (ParamField f : fields) {
            if (f.type() == FieldType.NUMBER && f.required() && !(p.get(f.key()) instanceof Number)) {
                throw new IllegalArgumentException("profile param '" + f.key() + "' is required and must be a number");
            }
        }
        for (ParamField f : fields) {
            if (f.type() == FieldType.NUMBER && !f.required() && p.containsKey(f.key()) && !(p.get(f.key()) instanceof Number)) {
                throw new IllegalArgumentException("profile param '" + f.key() + "' must be a number");
            }
        }
        for (ParamField f : fields) {
            if (f.type() == FieldType.NUMBER) continue;
            Object v = p.get(f.key());
            if (!f.required() && !p.containsKey(f.key())) continue;
            if (!(v instanceof List<?> list)) {
                throw new IllegalArgumentException("profile param '" + f.key() + (f.required() ? "' is required and must be a list" : "' must be a list"));
            }
            if (f.type() == FieldType.PAIR_LIST && !list.stream().allMatch(e -> e instanceof List<?> pair && pair.size() == 2)) {
                throw new IllegalArgumentException("profile param '" + f.key() + "' must be a list of [prevTag, nextTag] pairs");
            }
        }
        for (ParamField f : fields) {
            if (f.wholeNumber() && p.containsKey(f.key())
                    && (num(p, f.key()).signum() <= 0 || num(p, f.key()).stripTrailingZeros().scale() > 0)) {
                throw new IllegalArgumentException("profile param '" + f.key() + "' must be a whole number > 0");
            }
        }
        for (ParamField f : fields) {
            if (f.max() != null && p.get(f.key()) instanceof Number && num(p, f.key()).compareTo(f.max()) > 0) {
                throw new IllegalArgumentException("profile param '" + f.key() + "' must not exceed " + f.max().toPlainString());
            }
        }
        for (ParamField f : fields) {
            if (f.bound() == Bound.POSITIVE && f.required() && num(p, f.key()).signum() <= 0) {
                throw new IllegalArgumentException("profile param '" + f.key() + "' must be > 0");
            }
        }
        for (ParamField f : fields) {
            if (f.bound() == Bound.NON_NEGATIVE && f.required() && num(p, f.key()).signum() < 0) {
                throw new IllegalArgumentException("profile param '" + f.key() + "' must be >= 0");
            }
        }
        for (ParamField f : fields) {
            if (f.bound() == Bound.NON_NEGATIVE && !f.required() && p.get(f.key()) instanceof Number && num(p, f.key()).signum() < 0) {
                throw new IllegalArgumentException("profile param '" + f.key() + "' must be >= 0");
            }
        }
        processRules(ruleCode, p);
        pairOrdered(p, "hydrationMinPct", "hydrationMaxPct", false);
        if ("MAP_GAS".equals(ruleCode)) pairOrdered(p, "co2MinPct", "co2MaxPct", true);
        if ("AQL_SAMPLING".equals(ruleCode) && num(p, "acceptMaxDefectPct").compareTo(num(p, "conditionalMaxDefectPct")) > 0) {
            throw new IllegalArgumentException("acceptMaxDefectPct must not exceed conditionalMaxDefectPct");
        }
        if ("WATER_ACTIVITY".equals(ruleCode) && num(p, "shelfStableBelow").compareTo(num(p, "moldRiskMax")) > 0) {
            throw new IllegalArgumentException("shelfStableBelow must not exceed moldRiskMax");
        }
    }

    /** Ordering and cross-field limits of the process rules. */
    private static void processRules(String ruleCode, Map<String, Object> p) {
        switch (ruleCode) {
            case "PU_STERILITY" -> {
                if (p.containsKey("maxPu") && num(p, "maxPu").compareTo(num(p, "targetPu")) < 0) {
                    throw new IllegalArgumentException("maxPu must not be below targetPu");
                }
            }
            case "RAPID_COOLING" -> {
                if (num(p, "midC").compareTo(num(p, "hotC")) >= 0) throw new IllegalArgumentException("midC must be below hotC");
                if (num(p, "coldC").compareTo(num(p, "midC")) >= 0) throw new IllegalArgumentException("coldC must be below midC");
            }
            case "FREEZING_TIME" -> {
                if (num(p, "slowFactor").compareTo(BigDecimal.ONE) < 0) throw new IllegalArgumentException("profile param 'slowFactor' must be >= 1");
            }
            case "FRYING_OIL" -> {
                if (num(p, "tpmFilterPct").compareTo(num(p, "tpmDiscardPct")) > 0) {
                    throw new IllegalArgumentException("tpmFilterPct must not exceed tpmDiscardPct");
                }
                if (num(p, "ffaFilterPct").compareTo(num(p, "ffaDiscardPct")) > 0) {
                    throw new IllegalArgumentException("ffaFilterPct must not exceed ffaDiscardPct");
                }
            }
            case "SEASONING_RATIO" -> {
                if (num(p, "minGPerKg").compareTo(num(p, "maxGPerKg")) > 0) throw new IllegalArgumentException("minGPerKg must not exceed maxGPerKg");
                if (num(p, "maxGPerKg").compareTo(num(p, "clumpingGPerKg")) > 0) throw new IllegalArgumentException("maxGPerKg must not exceed clumpingGPerKg");
            }
            case "FERMENTATION" -> {
                if (num(p, "overAcidPh").compareTo(num(p, "targetPh")) >= 0) throw new IllegalArgumentException("overAcidPh must be below targetPh");
                if (num(p, "harvestStartHours").compareTo(num(p, "harvestEndHours")) > 0) {
                    throw new IllegalArgumentException("harvestStartHours must not exceed harvestEndHours");
                }
            }
            case "CIP_VERIFY" -> {
                if (num(p, "washConcMinPct").compareTo(num(p, "washConcMaxPct")) > 0) {
                    throw new IllegalArgumentException("washConcMinPct must not exceed washConcMaxPct");
                }
                if (num(p, "sanitizeConcMinPct").compareTo(num(p, "sanitizeConcMaxPct")) > 0) {
                    throw new IllegalArgumentException("sanitizeConcMinPct must not exceed sanitizeConcMaxPct");
                }
            }
            default -> { }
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
