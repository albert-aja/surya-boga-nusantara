package com.pms.coldchain;

import static org.assertj.core.api.Assertions.assertThat;

import com.pms.engine.rules.TempReading;
import com.pms.inventory.StockLotQuery.LotStock;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class FefoRankerTest {

    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");
    private static final Map<String, Object> Q10 = Map.of("q10", 2.0, "refTempC", 4.0, "lowHours", 24.0);

    private static Instant h(long hours) {
        return T0.plusSeconds(hours * 3600);
    }

    private static LotStock lot(String no, Long expiryHours) {
        return new LotStock(UUID.randomUUID(), no, T0, expiryHours == null ? null : h(expiryHours), BigDecimal.TEN, T0);
    }

    private static Function<LotStock, List<TempReading>> constantTemp(Map<String, String> tempByLot, Instant now) {
        return l -> List.of(new TempReading(T0, new BigDecimal(tempByLot.getOrDefault(l.lotNo(), "4"))),
                new TempReading(now, new BigDecimal(tempByLot.getOrDefault(l.lotNo(), "4"))));
    }

    @Test
    void emptyInputGivesEmptyRanking() {
        assertThat(FefoRanker.rank(List.of(), l -> List.of(), Q10, h(10))).isEmpty();
    }

    @Test
    void warmerHistoryRanksFirstWhenExpiryIsTheSame() {
        Instant now = h(30);
        List<RankedLot> r = FefoRanker.rank(List.of(lot("COLD", 200L), lot("WARM", 200L)), constantTemp(Map.of("WARM", "14"), now), Q10, now);
        assertThat(r).extracting(RankedLot::lotNo).containsExactly("WARM", "COLD");
        assertThat(r).extracting(RankedLot::priority).containsExactly(1, 2);
        assertThat(r.get(0).remainingHours()).isEqualByComparingTo("140.00"); // 200 - 30 h x 2^((14-4)/10) = 200 - 60
        assertThat(r.get(1).remainingHours()).isEqualByComparingTo("170.00"); // 200 - 30 h at the reference temperature
    }

    @Test
    void effectiveLifeBeatsPlainExpiryOrder() {
        Instant now = h(30);
        // X expires earlier (100h) but stayed cold: 100 - 30 = 70 left. Y expires later (120h) but stayed warm: 120 - 60 = 60 left.
        List<RankedLot> r = FefoRanker.rank(List.of(lot("X", 100L), lot("Y", 120L)), constantTemp(Map.of("Y", "14"), now), Q10, now);
        assertThat(r).extracting(RankedLot::lotNo).containsExactly("Y", "X");
        assertThat(r.get(0).remainingHours()).isEqualByComparingTo("60.00");
        assertThat(r.get(1).remainingHours()).isEqualByComparingTo("70.00");
        assertThat(r.get(0).consumedHours()).isEqualByComparingTo("60.00");
    }

    @Test
    void equalRemainingHoursBreakTiesByLotNumber() {
        Instant now = h(10);
        List<RankedLot> r = FefoRanker.rank(List.of(lot("B", 100L), lot("A", 100L)), constantTemp(Map.of(), now), Q10, now);
        assertThat(r).extracting(RankedLot::lotNo).containsExactly("A", "B");
    }

    @Test
    void lotsWithoutExpiryComeAfterTheOthers() {
        Instant now = h(10);
        List<RankedLot> r = FefoRanker.rank(List.of(lot("NOEXP", null), lot("EXP", 500L)), constantTemp(Map.of(), now), Q10, now);
        assertThat(r).extracting(RankedLot::lotNo).containsExactly("EXP", "NOEXP");
        assertThat(r.get(1).remainingHours()).isNull();
    }

    @Test
    void aLotWhoseDecayExceedsItsLifeIsListedLastWithTheExpiredFlag() {
        Instant now = h(15);
        // 20h of life, 15h at 24C: multiplier 2^2 = 4, so 60h consumed
        List<RankedLot> r = FefoRanker.rank(List.of(lot("GONE", 20L), lot("OK", 400L)), constantTemp(Map.of("GONE", "24"), now), Q10, now);
        assertThat(r).extracting(RankedLot::lotNo).containsExactly("OK", "GONE");
        assertThat(r.get(1).flagCodes()).contains("SHELF_LIFE_EXPIRED");
    }

    @Test
    void lowRemainingLifeIsFlagged() {
        Instant now = h(80);
        List<RankedLot> r = FefoRanker.rank(List.of(lot("LOW", 100L)), constantTemp(Map.of(), now), Q10, now);
        assertThat(r.get(0).flagCodes()).contains("SHELF_LIFE_LOW");
    }

    @Test
    void aLotKeptVeryColdIsStillCappedByItsPrintedExpiry() {
        Instant now = h(30);
        // COLDROOM: 40h printed life from stock-in, 30h at -18C (multiplier < 1) so the Q10 life would exceed what the label allows.
        // NORMAL: 60h printed life, at the reference temperature: 30h left.
        List<RankedLot> r = FefoRanker.rank(List.of(lot("COLDROOM", 40L), lot("NORMAL", 60L)),
                constantTemp(Map.of("COLDROOM", "-18"), now), Q10, now);
        assertThat(r).extracting(RankedLot::lotNo).containsExactly("COLDROOM", "NORMAL");
        assertThat(r.get(0).remainingHours()).isEqualByComparingTo("10.00"); // label expiry in 10 h, not the longer Q10 figure
        assertThat(r.get(0).flagCodes()).contains("LABEL_EXPIRY_FIRST", "SHELF_LIFE_LOW");
        assertThat(r.get(1).flagCodes()).doesNotContain("LABEL_EXPIRY_FIRST");
    }
}
