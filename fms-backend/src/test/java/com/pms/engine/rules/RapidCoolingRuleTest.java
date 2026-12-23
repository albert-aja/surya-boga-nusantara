package com.pms.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.core.RuleResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RapidCoolingRuleTest {

    private static final Instant T0 = Instant.parse("2026-12-18T00:00:00Z");
    private final RapidCoolingRule rule = new RapidCoolingRule();
    private final Map<String, Object> params = Map.of("hotC", 60, "midC", 21, "coldC", 5, "stage1MaxMinutes", 120, "stage2MaxMinutes", 240);

    private static Instant at(long minutes) {
        return T0.plusSeconds(minutes * 60);
    }

    private static TempReading r(long minutes, String temp) {
        return new TempReading(at(minutes), new BigDecimal(temp));
    }

    private static List<String> codes(RuleResult res) {
        return res.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsRapidCooling() {
        assertThat(rule.code()).isEqualTo("RAPID_COOLING");
    }

    @Test
    void bothStagesInTimeIsOnTrackWithMinutes() {
        RuleResult res = rule.evaluate(new CoolingInput(List.of(r(0, "70"), r(100, "21"), r(300, "5")), at(300)), params);
        assertThat(res.metrics().get("stage1Minutes")).isEqualByComparingTo("100.0");
        assertThat(res.metrics().get("stage2Minutes")).isEqualByComparingTo("200.0");
        assertThat(codes(res)).containsExactly("COOLING_ON_TRACK");
    }

    @Test
    void aBreachBySecondsIsNotRoundedAway() {
        TempReading late = new TempReading(at(120).plusSeconds(2), new BigDecimal("21"));
        assertThat(codes(rule.evaluate(new CoolingInput(List.of(r(0, "70"), late), at(121)), params)))
                .containsExactly("DANGER_ZONE_BREACH_QUARANTINE");
    }

    @Test
    void slowFirstStageIsABreach() {
        assertThat(codes(rule.evaluate(new CoolingInput(List.of(r(0, "70"), r(130, "21"), r(200, "5")), at(200)), params)))
                .containsExactly("DANGER_ZONE_BREACH_QUARANTINE");
    }

    @Test
    void slowSecondStageIsABreach() {
        assertThat(codes(rule.evaluate(new CoolingInput(List.of(r(0, "70"), r(100, "21"), r(350, "5")), at(350)), params)))
                .containsExactly("DANGER_ZONE_BREACH_QUARANTINE");
    }

    @Test
    void anOpenFirstStageBreachesOnceTheLimitHasPassed() {
        List<TempReading> readings = List.of(r(0, "70"), r(50, "40"));
        assertThat(codes(rule.evaluate(new CoolingInput(readings, at(150)), params))).containsExactly("DANGER_ZONE_BREACH_QUARANTINE");
        assertThat(codes(rule.evaluate(new CoolingInput(readings, at(100)), params))).containsExactly("COOLING_ON_TRACK");
    }

    @Test
    void anOpenSecondStageIsMeasuredFromTheMidReading() {
        RuleResult res = rule.evaluate(new CoolingInput(List.of(r(0, "70"), r(100, "21")), at(200)), params);
        assertThat(res.metrics().get("stage2Minutes")).isEqualByComparingTo("100.0");
        assertThat(codes(res)).containsExactly("COOLING_ON_TRACK");
    }

    @Test
    void exactlyTheLimitIsNotABreach() {
        assertThat(codes(rule.evaluate(new CoolingInput(List.of(r(0, "70"), r(120, "21")), at(120)), params))).containsExactly("COOLING_ON_TRACK");
    }

    @Test
    void coolerReadingsBeforeTheHotPointAreIgnored() {
        RuleResult res = rule.evaluate(new CoolingInput(List.of(r(0, "30"), r(10, "65"), r(60, "21")), at(60)), params);
        assertThat(res.metrics().get("stage1Minutes")).isEqualByComparingTo("50.0");
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(new CoolingInput(List.of(r(0, "30"), r(10, "40")), at(10)), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new CoolingInput(List.of(r(0, "70"), r(10, "40")), at(5)), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new CoolingInput(List.of(r(0, "70"), r(10, "40")), null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new CoolingInput(List.of(), at(5)), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new CoolingInput(List.of(r(10, "70"), r(0, "40")), at(20)), params)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badParamsAreRejected() {
        CoolingInput in = new CoolingInput(List.of(r(0, "70")), at(10));
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("hotC", 21, "midC", 21, "coldC", 5, "stage1MaxMinutes", 120, "stage2MaxMinutes", 240)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("hotC");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("hotC", 60, "midC", 21, "coldC", 5, "stage1MaxMinutes", 0, "stage2MaxMinutes", 240)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("stage1MaxMinutes");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("hotC", 60, "midC", 21, "coldC", 5, "stage1MaxMinutes", 120)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("stage2MaxMinutes");
    }

    @Test
    void aSingleDropStraightToColdCompletesBothStagesAtOnce() {
        RuleResult res = rule.evaluate(new CoolingInput(List.of(r(0, "70"), r(100, "4")), at(100)), params);
        assertThat(res.metrics().get("stage2Minutes")).isEqualByComparingTo("0.0");
        assertThat(codes(res)).containsExactly("COOLING_ON_TRACK");
    }

    @Test
    void theClockStartsWhenTheDropFromHotBeginsNotAtTheFirstHotReading() {
        RuleResult res = rule.evaluate(new CoolingInput(List.of(r(0, "75"), r(60, "75"), r(120, "74"), r(150, "20"), r(200, "4")), at(200)), params);
        assertThat(codes(res)).containsExactly("COOLING_ON_TRACK");
        assertThat(res.metrics().get("stage1Minutes")).isEqualByComparingTo("30.0");
    }
}
