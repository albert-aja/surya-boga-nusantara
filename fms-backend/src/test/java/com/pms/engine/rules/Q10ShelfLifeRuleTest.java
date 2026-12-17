package com.pms.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.core.RuleResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class Q10ShelfLifeRuleTest {

    private static final Instant T0 = Instant.parse("2026-12-17T00:00:00Z");
    private final Q10ShelfLifeRule rule = new Q10ShelfLifeRule();
    private final Map<String, Object> params = Map.of("q10", 2.0, "refTempC", 4.0, "lowHours", 24.0);

    private static TempReading at(long hours, String temp) {
        return new TempReading(T0.plusSeconds(hours * 3600), new BigDecimal(temp));
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsQ10ShelfLife() {
        assertThat(rule.code()).isEqualTo("Q10_SHELF_LIFE");
    }

    @Test
    void atReferenceTempConsumesRealTime() {
        RuleResult r = rule.evaluate(new Q10Input(new BigDecimal("100"), List.of(at(0, "4"), at(10, "4"))), params);
        assertThat(r.metrics().get("consumedHours")).isEqualByComparingTo("10.00");
        assertThat(r.metrics().get("remainingHours")).isEqualByComparingTo("90.00");
        assertThat(codes(r)).isEmpty();
    }

    @Test
    void tenDegreesWarmerDoublesConsumptionAndFlagsExcursion() {
        RuleResult r = rule.evaluate(new Q10Input(new BigDecimal("100"), List.of(at(0, "14"), at(10, "14"))), params);
        assertThat(r.metrics().get("consumedHours")).isEqualByComparingTo("20.00");
        assertThat(r.metrics().get("remainingHours")).isEqualByComparingTo("80.00");
        assertThat(codes(r)).containsExactly("THERMAL_EXCURSION_MINOR");
    }

    @Test
    void runningOutFlagsExpired() {
        RuleResult r = rule.evaluate(new Q10Input(new BigDecimal("5"), List.of(at(0, "4"), at(10, "4"))), params);
        assertThat(r.metrics().get("remainingHours")).isLessThanOrEqualTo(BigDecimal.ZERO);
        assertThat(codes(r)).contains("SHELF_LIFE_EXPIRED");
    }

    @Test
    void lowRemainingFlagsLow() {
        RuleResult r = rule.evaluate(new Q10Input(new BigDecimal("22"), List.of(at(0, "4"), at(10, "4"))), params);
        assertThat(r.metrics().get("remainingHours")).isEqualByComparingTo("12.00");
        assertThat(codes(r)).containsExactly("SHELF_LIFE_LOW");
    }

    @Test
    void readingsOutOfOrderAreRejected() {
        assertThatThrownBy(() -> rule.evaluate(
                new Q10Input(new BigDecimal("100"), List.of(at(10, "4"), at(0, "4"))), params))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fewerThanTwoReadingsConsumeNothing() {
        RuleResult r = rule.evaluate(new Q10Input(new BigDecimal("100"), List.of(at(0, "4"))), params);
        assertThat(r.metrics().get("consumedHours")).isEqualByComparingTo("0.00");
        assertThat(r.metrics().get("remainingHours")).isEqualByComparingTo("100.00");
        assertThat(codes(r)).isEmpty();
    }

    @Test
    void nullReadingOrFieldsAreRejectedWithClearMessage() {
        java.util.ArrayList<TempReading> withNull = new java.util.ArrayList<>(List.of(at(0, "4")));
        withNull.add(null);
        assertThatThrownBy(() -> rule.evaluate(new Q10Input(new BigDecimal("100"), withNull), params))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("reading");
        assertThatThrownBy(() -> rule.evaluate(new Q10Input(new BigDecimal("100"),
                List.of(new TempReading(null, new BigDecimal("4")), at(1, "4"))), params))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("reading");
        assertThatThrownBy(() -> rule.evaluate(new Q10Input(new BigDecimal("100"),
                List.of(new TempReading(T0, null), at(1, "4"))), params))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("reading");
    }

    @Test
    void nonPositiveQ10AndNegativeHoursAreRejected() {
        List<TempReading> two = List.of(at(0, "4"), at(10, "4"));
        assertThatThrownBy(() -> rule.evaluate(new Q10Input(new BigDecimal("100"), two),
                Map.of("q10", 0.0, "refTempC", 4.0, "lowHours", 24.0)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("q10");
        assertThatThrownBy(() -> rule.evaluate(new Q10Input(new BigDecimal("-1"), two), params))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("remainingHours");
        assertThatThrownBy(() -> rule.evaluate(new Q10Input(new BigDecimal("100"), two),
                Map.of("q10", 2.0, "refTempC", 4.0, "lowHours", -1.0)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("lowHours");
    }
}
