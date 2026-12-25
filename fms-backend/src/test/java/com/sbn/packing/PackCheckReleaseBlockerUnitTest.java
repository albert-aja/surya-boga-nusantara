package com.sbn.packing;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProcessProfileService;
import com.sbn.engine.profile.ProfileTestSupport;
import com.sbn.support.InMemoryProfileRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PackCheckReleaseBlockerUnitTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-18T03:00:00Z"), ZoneOffset.UTC);
    private static final UUID FACTORY = UUID.randomUUID(), FACTORY_2 = UUID.randomUUID(), OTHER = UUID.randomUUID();
    private static final UUID ITEM = UUID.randomUUID(), LOT = UUID.randomUUID();
    private static final Map<String, Object> NET = Map.of("labelWeightG", 500, "mavG", 15, "giveawayWarnG", 5, "maxT1SharePct", 2.5);

    private final PackCheckServiceUnitTest.MemStore store = new PackCheckServiceUnitTest.MemStore();
    private Set<UUID> holders = Set.of(FACTORY);
    private final LotLookup lots = id -> id.equals(LOT) ? Optional.of(new LotRef(LOT, ITEM, "QUARANTINE", holders)) : Optional.empty();
    private final InMemoryProfileRepository repo = new InMemoryProfileRepository();
    private final ProcessProfileService profiles = new ProcessProfileService(repo, CLOCK);
    private final PackCheckReleaseBlocker blocker = new PackCheckReleaseBlocker(store, lots, profiles, CLOCK, new NoPackMatch());

    private void profile(UUID factory, UUID item, String rule, Map<String, Object> params) {
        ProcessProfile p = profiles.create(factory, rule, item, LocalDate.of(2026, 1, 1), params);
        ProfileTestSupport.activate(profiles, p.getId());
    }

    private void check(String type, boolean blocking) {
        store.insert(new PackCheck(UUID.randomUUID(), FACTORY, LOT, ITEM, type, UUID.randomUUID(), blocking ? "UNDERWEIGHT_LEGAL_STOP" : "",
                blocking, Instant.now(), null), UUID.randomUUID());
    }

    @Test
    void noChecksAndNoProfilesMeansNoObjection() {
        assertThat(blocker.blockReason(LOT)).isEmpty();
        assertThat(blocker.blockReason(UUID.randomUUID())).isEmpty();
    }

    @Test
    void aBlockingLatestCheckBlocksAnyRouteToAvailable() {
        check("NET_WEIGHT", true);
        assertThat(blocker.blockReason(LOT)).isPresent().get().asString().contains("NET_WEIGHT").contains("UNDERWEIGHT_LEGAL_STOP");
    }

    @Test
    void aLaterPassingCheckClearsIt() {
        check("MAP", true);
        check("MAP", false);
        assertThat(blocker.blockReason(LOT)).isEmpty();
    }

    @Test
    void eachCheckTypeIsJudgedOnItsOwnLatest() {
        check("NET_WEIGHT", false);
        check("MAP", true);
        assertThat(blocker.blockReason(LOT)).isPresent().get().asString().contains("MAP");
    }

    @Test
    void itemSpecificProfileInAHoldingFactoryRequiresACheck() {
        profile(FACTORY, ITEM, "NET_WEIGHT", NET);
        assertThat(blocker.blockReason(LOT)).isPresent().get().asString().contains("NET_WEIGHT").contains("required");
        check("NET_WEIGHT", false);
        assertThat(blocker.blockReason(LOT)).isEmpty();
    }

    @Test
    void factoryWideProfileDoesNotRequireACheck() {
        profile(FACTORY, null, "NET_WEIGHT", NET);
        assertThat(blocker.blockReason(LOT)).isEmpty();
    }

    @Test
    void profileOnlyInANonHoldingFactoryIsIgnored() {
        profile(OTHER, ITEM, "NET_WEIGHT", NET);
        assertThat(blocker.blockReason(LOT)).isEmpty();
    }

    @Test
    void anyHoldingFactoryWithAProfileRequiresTheCheck() {
        holders = Set.of(FACTORY, FACTORY_2);
        profile(FACTORY_2, ITEM, "MAP_GAS", Map.of("o2MaxPct", 2.0));
        assertThat(blocker.blockReason(LOT)).isPresent().get().asString().contains("MAP");
    }
}
