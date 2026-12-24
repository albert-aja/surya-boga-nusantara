package com.sbn.engine.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.profile.RuleParamCatalog.Bound;
import com.sbn.engine.profile.RuleParamCatalog.FieldType;
import com.sbn.engine.profile.RuleParamCatalog.ParamField;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class RuleParamCatalogTest {

    private static ParamField field(String rule, String key) {
        return RuleParamCatalog.fields(rule).stream().filter(f -> f.key().equals(key)).findFirst()
                .orElseThrow(() -> new AssertionError(rule + " has no field " + key));
    }

    @Test
    void coversExactlyTheValidatorRules() {
        assertThat(RuleParamCatalog.ruleCodes()).containsExactlyInAnyOrder("HALAL_CERT_GATE", "WATER_ACTIVITY", "AQL_SAMPLING",
                "Q10_SHELF_LIFE", "BAKERS_PERCENT", "MOISTURE_CURVE", "NET_WEIGHT", "MAP_GAS", "PU_STERILITY", "RAPID_COOLING",
                "FREEZING_TIME", "FRYING_OIL", "BRINE", "SEASONING_RATIO", "PEARSON_STANDARDIZATION", "FERMENTATION", "CIP_VERIFY",
                "CHANGEOVER", "ALLOCATION_SHELF_LIFE", "PACKAGING_MATCH");
    }

    @Test
    void optionalNumbersAreNotRequired() {
        assertThat(field("PU_STERILITY", "maxPu").required()).isFalse();
        assertThat(field("PU_STERILITY", "targetPu").required()).isTrue();
        assertThat(field("MAP_GAS", "co2MinPct").required()).isFalse();
        assertThat(field("MAP_GAS", "co2MaxPct").required()).isFalse();
    }

    @Test
    void boundsMatch() {
        ParamField q10 = field("Q10_SHELF_LIFE", "q10");
        assertThat(q10.bound()).isEqualTo(Bound.POSITIVE);
        assertThat(q10.max()).isEqualByComparingTo(BigDecimal.TEN);
        ParamField stale = field("Q10_SHELF_LIFE", "staleAfterMinutes");
        assertThat(stale.required()).isFalse();
        assertThat(stale.bound()).isEqualTo(Bound.POSITIVE);
        assertThat(stale.wholeNumber()).isTrue();
        for (String key : List.of("maxHours", "maxBatches")) {
            assertThat(field("FRYING_OIL", key).required()).isFalse();
            assertThat(field("FRYING_OIL", key).bound()).isEqualTo(Bound.NON_NEGATIVE);
        }
        assertThat(field("BRINE", "nitriteMaxPpm").required()).isFalse();
        assertThat(field("BRINE", "nitriteMaxPpm").bound()).isEqualTo(Bound.NON_NEGATIVE);
        assertThat(field("BRINE", "saltMinPct").type()).isEqualTo(FieldType.NUMBER);
    }

    @Test
    void changeoverHasRequiredPairsAndOptionalWetCleanTags() {
        assertThat(RuleParamCatalog.fields("CHANGEOVER")).containsExactly(
                new ParamField("incompatible", FieldType.PAIR_LIST, true, Bound.NONE, null, false),
                new ParamField("wetCleanRequiredTags", FieldType.LIST, false, Bound.NONE, null, false));
    }

    @Test
    void waterActivityHasOptionalMoistureMax() {
        assertThat(field("WATER_ACTIVITY", "moistureMaxPct").required()).isFalse();
        assertThat(field("WATER_ACTIVITY", "moistureMaxPct").bound()).isEqualTo(Bound.NON_NEGATIVE);
    }

    @Test
    void unknownCodeThrows() {
        assertThatThrownBy(() -> RuleParamCatalog.fields("NOPE")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown rule code NOPE");
    }

    @Test
    void requiresItemOnlyForPackOut() {
        assertThat(RuleParamCatalog.requiresItem("NET_WEIGHT")).isTrue();
        assertThat(RuleParamCatalog.requiresItem("MAP_GAS")).isTrue();
        assertThat(RuleParamCatalog.requiresItem("BRINE")).isFalse();
    }
}
