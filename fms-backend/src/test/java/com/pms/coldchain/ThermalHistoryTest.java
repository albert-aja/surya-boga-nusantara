package com.pms.coldchain;

import static org.assertj.core.api.Assertions.assertThat;

import com.pms.engine.rules.TempReading;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ThermalHistoryTest {

    private static final Instant STOCKED = Instant.parse("2026-12-10T00:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final BigDecimal REF = new BigDecimal("4");
    private static final UUID WH = UUID.randomUUID();

    private static ZoneReading r(long hoursAfterStock, String temp) {
        return new ZoneReading(UUID.randomUUID(), WH, STOCKED.plusSeconds(hoursAfterStock * 3600), new BigDecimal(temp));
    }

    private static List<BigDecimal> temps(List<TempReading> pts) {
        return pts.stream().map(TempReading::tempC).toList();
    }

    @Test
    void noReadingsMeansTheReferenceTempFromStockInToNow() {
        List<TempReading> h = ThermalHistory.build(STOCKED, NOW, List.of(), null, REF);
        assertThat(h).hasSize(2);
        assertThat(h.get(0).at()).isEqualTo(STOCKED);
        assertThat(h.get(1).at()).isEqualTo(NOW);
        assertThat(temps(h)).allSatisfy(t -> assertThat(t).isEqualByComparingTo("4"));
    }

    @Test
    void readingsBecomePointsAndTheLastTempCarriesToNow() {
        List<TempReading> h = ThermalHistory.build(STOCKED, NOW, List.of(r(2, "6"), r(5, "9")), null, REF);
        assertThat(h).extracting(TempReading::at).containsExactly(STOCKED, STOCKED.plusSeconds(2 * 3600), STOCKED.plusSeconds(5 * 3600), NOW);
        assertThat(temps(h)).extracting(BigDecimal::intValue).containsExactly(4, 6, 9, 9);
    }

    @Test
    void tempBeforeFirstReadingIsUsedForTheStart() {
        List<TempReading> h = ThermalHistory.build(STOCKED, NOW, List.of(r(2, "6")), new BigDecimal("12"), REF);
        assertThat(h.get(0).tempC()).isEqualByComparingTo("12");
    }

    @Test
    void aReadingAtExactlyStockInReplacesTheStartTemp() {
        List<TempReading> h = ThermalHistory.build(STOCKED, NOW, List.of(r(0, "7"), r(3, "8")), new BigDecimal("12"), REF);
        assertThat(h.get(0).tempC()).isEqualByComparingTo("7");
        assertThat(h).hasSize(3); // start, 3h, now
    }

    @Test
    void readingsAfterNowAreIgnoredAndAReadingAtNowIsNotDuplicated() {
        List<TempReading> h = ThermalHistory.build(STOCKED, NOW,
                List.of(r(4, "5"), new ZoneReading(UUID.randomUUID(), WH, NOW, new BigDecimal("6")), r(20, "30")), null, REF);
        assertThat(h).extracting(TempReading::at).containsExactly(STOCKED, STOCKED.plusSeconds(4 * 3600), NOW);
        assertThat(h.get(2).tempC()).isEqualByComparingTo("6");
    }

    @Test
    void nowNotAfterStockInGivesASinglePoint() {
        assertThat(ThermalHistory.build(STOCKED, STOCKED, List.of(), null, REF)).hasSize(1);
        assertThat(ThermalHistory.build(STOCKED, STOCKED.minusSeconds(5), List.of(), null, REF)).hasSize(1);
    }
}
