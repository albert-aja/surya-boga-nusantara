package com.sbn.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.core.RuleResult;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NetWeightRuleTest {

    private final NetWeightRule rule = new NetWeightRule();
    private final Map<String, Object> params = Map.of("labelWeightG", 500, "mavG", 15, "giveawayWarnG", 5, "maxT1SharePct", 2.5);

    private static List<BigDecimal> w(String... v) {
        return Arrays.stream(v).map(BigDecimal::new).toList();
    }

    private static List<BigDecimal> many(int count, String each, String... others) {
        List<BigDecimal> l = new ArrayList<>();
        for (int i = 0; i < count; i++) l.add(new BigDecimal(each));
        for (String o : others) l.add(new BigDecimal(o));
        return l;
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsNetWeight() {
        assertThat(rule.code()).isEqualTo("NET_WEIGHT");
    }

    @Test
    void healthyLotHasMeanAndGiveawayAndNoFlags() {
        RuleResult r = rule.evaluate(new NetWeightInput(w("502", "503", "501", "504"), null), params);
        assertThat(r.metrics().get("meanG")).isEqualByComparingTo("502.500");
        assertThat(r.metrics().get("giveawayPerUnitG")).isEqualByComparingTo("2.500");
        assertThat(r.metrics().get("sampleCount")).isEqualByComparingTo("4");
        assertThat(r.metrics()).doesNotContainKey("giveawayKg");
        assertThat(codes(r)).isEmpty();
    }

    @Test
    void giveawayKgUsesUnitsInLot() {
        RuleResult r = rule.evaluate(new NetWeightInput(w("502", "503", "501", "504"), new BigDecimal("1000")), params);
        assertThat(r.metrics().get("giveawayKg")).isEqualByComparingTo("2.500");
    }

    @Test
    void highGiveawayWarnsWithoutBlocking() {
        RuleResult r = rule.evaluate(new NetWeightInput(w("509", "510", "511"), null), params);
        assertThat(codes(r)).containsExactly("HIGH_GIVEAWAY_RECALIBRATE_FILLER");
    }

    @Test
    void meanEqualToLabelIsLegalAndMeanBelowBlocks() {
        assertThat(codes(rule.evaluate(new NetWeightInput(w("499", "501"), null), params))).isEmpty();
        assertThat(codes(rule.evaluate(new NetWeightInput(w("499", "499"), null), params))).containsExactly("UNDERWEIGHT_LEGAL_STOP");
    }

    @Test
    void anySampleBelowT2BlocksEvenWithGoodMean() {
        RuleResult r = rule.evaluate(new NetWeightInput(many(19, "502", "469"), null), params);
        assertThat(r.metrics().get("meanG")).isGreaterThanOrEqualTo(new BigDecimal("500"));
        assertThat(codes(r)).contains("UNDERWEIGHT_LEGAL_STOP");
    }

    @Test
    void t1ShareAboveTheLimitBlocksAndAtOrBelowDoesNot() {
        RuleResult over = rule.evaluate(new NetWeightInput(many(19, "505", "480"), null), params);
        assertThat(over.metrics().get("t1SharePct")).isEqualByComparingTo("5.00");
        assertThat(codes(over)).contains("UNDERWEIGHT_LEGAL_STOP");
        RuleResult ok = rule.evaluate(new NetWeightInput(many(49, "505", "480"), null), params);
        assertThat(ok.metrics().get("t1SharePct")).isEqualByComparingTo("2.00");
        assertThat(codes(ok)).isEmpty();
    }

    @Test
    void sampleExactlyAtT1IsNotBelowIt() {
        assertThat(codes(rule.evaluate(new NetWeightInput(many(19, "505", "485"), null), params))).isEmpty();
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(new NetWeightInput(List.of(), null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new NetWeightInput(null, null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new NetWeightInput(w("0", "500"), null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new NetWeightInput(w("-5", "500"), null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new NetWeightInput(w("500"), new BigDecimal("-1")), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new NetWeightInput(Arrays.asList(new BigDecimal("500"), null), null), params))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badParamsAreRejected() {
        NetWeightInput in = new NetWeightInput(w("500"), null);
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("labelWeightG", 0, "mavG", 15, "giveawayWarnG", 5, "maxT1SharePct", 2.5)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("labelWeightG");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("mavG", 15, "giveawayWarnG", 5, "maxT1SharePct", 2.5)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("labelWeightG");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("labelWeightG", 500, "mavG", 0, "giveawayWarnG", 5, "maxT1SharePct", 2.5)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mavG");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("labelWeightG", 500, "mavG", 15, "giveawayWarnG", -1, "maxT1SharePct", 2.5)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("giveawayWarnG");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("labelWeightG", 500, "mavG", 15, "giveawayWarnG", 5)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxT1SharePct");
    }

    @Test
    void comparesExactlyNotOnRoundedValues() {
        // true mean 499.9996 g rounds to 500.000 but is still below the label
        assertThat(codes(rule.evaluate(new NetWeightInput(w("499.9996"), null), params))).containsExactly("UNDERWEIGHT_LEGAL_STOP");
        // 1 of 3 below T1 is 33.333...%, above a 33.33% limit even though it rounds to 33.33
        Map<String, Object> p = Map.of("labelWeightG", 500, "mavG", 15, "giveawayWarnG", 50, "maxT1SharePct", 33.33);
        assertThat(codes(rule.evaluate(new NetWeightInput(w("520", "520", "484"), null), p))).contains("UNDERWEIGHT_LEGAL_STOP");
    }
}
