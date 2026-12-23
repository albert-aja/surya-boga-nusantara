package com.sbn.coldchain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.ConflictException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReadingServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");
    private static final UUID WH = UUID.randomUUID(), USER = UUID.randomUUID();
    private final MemReadingStore store = new MemReadingStore();
    private final ReadingService service = new ReadingService(store, Clock.fixed(NOW, ZoneOffset.UTC));

    private ZoneReading add(String temp, Instant at) {
        return service.add(WH, at, temp == null ? null : new BigDecimal(temp), USER);
    }

    @Test
    void storesAValidReading() {
        ZoneReading r = add("4.5", NOW.minusSeconds(60));
        assertThat(r.tempC()).isEqualByComparingTo("4.5");
        assertThat(store.rows).hasSize(1);
    }

    @Test
    void rangeEdgesAreInclusive() {
        add("-80", NOW.minusSeconds(120));
        add("60", NOW.minusSeconds(110));
        assertThatThrownBy(() -> add("-80.01", NOW.minusSeconds(100))).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("TEMP_OUT_OF_RANGE");
        assertThatThrownBy(() -> add("60.01", NOW.minusSeconds(90))).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("TEMP_OUT_OF_RANGE");
    }

    @Test
    void futureBeyondFiveMinutesIsRejected() {
        add("4", NOW.plusSeconds(240));
        assertThatThrownBy(() -> add("4", NOW.plusSeconds(301))).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("READING_IN_FUTURE");
    }

    @Test
    void duplicateTimestampConflicts() {
        add("4", NOW.minusSeconds(60));
        assertThatThrownBy(() -> add("5", NOW.minusSeconds(60))).isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("DUPLICATE_READING");
    }

    @Test
    void missingValuesAreInvalid() {
        assertThatThrownBy(() -> add(null, NOW)).isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("READING_INVALID");
        assertThatThrownBy(() -> service.add(WH, null, BigDecimal.ONE, USER)).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("READING_INVALID");
    }

    @Test
    void listIsOrderedAndNotTruncatedWhenSmall() {
        for (int i = 0; i < 5; i++) add("4", NOW.minusSeconds(100 - i));
        ReadingService.ReadingList l = service.list(WH, NOW.minusSeconds(200), NOW);
        assertThat(l.readings()).extracting(ZoneReading::measuredAt).isSorted();
        assertThat(l.readings()).hasSize(5);
        assertThat(l.truncated()).isFalse();
    }

    @Test
    void listTellsTheCallerWhenRowsWereCut() {
        for (int i = 0; i < ReadingService.MAX_ROWS + 5; i++) store.insert(WH, NOW.minusSeconds(100000 - i), BigDecimal.ONE, "MANUAL", USER);
        ReadingService.ReadingList l = service.list(WH, NOW.minusSeconds(200000), NOW);
        assertThat(l.readings()).hasSize(ReadingService.MAX_ROWS);
        assertThat(l.truncated()).isTrue();
        assertThat(l.readings().get(l.readings().size() - 1).measuredAt()).isEqualTo(NOW.minusSeconds(100000 - (ReadingService.MAX_ROWS + 4)));
    }

    @Test
    void backwardsRangeIsRejected() {
        assertThatThrownBy(() -> service.list(WH, NOW, NOW.minusSeconds(60))).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("READING_RANGE_INVALID");
    }
}
