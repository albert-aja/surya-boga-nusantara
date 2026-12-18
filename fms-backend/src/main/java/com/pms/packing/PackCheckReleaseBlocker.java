package com.pms.packing;

import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProcessProfileService;
import com.pms.platform.compliance.LotReleaseBlocker;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Whatever route is used (QA release, QC pass, NCR), a lot cannot become AVAILABLE while its latest pack check is blocking,
 * or while a required check is missing (an item-specific pack-out profile is active in a factory that holds the lot).
 */
@Service
class PackCheckReleaseBlocker implements LotReleaseBlocker {

    private record CheckKind(String checkType, String ruleCode) { }

    private static final List<CheckKind> KINDS = List.of(
            new CheckKind(PackCheckService.NET_WEIGHT, "NET_WEIGHT"), new CheckKind(PackCheckService.MAP, "MAP_GAS"));

    private final PackCheckStore store;
    private final LotLookup lots;
    private final ProcessProfileService profiles;
    private final Clock clock;

    PackCheckReleaseBlocker(PackCheckStore store, LotLookup lots, ProcessProfileService profiles, Clock clock) {
        this.store = store;
        this.lots = lots;
        this.profiles = profiles;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> blockReason(UUID lotId) {
        Optional<LotRef> found = lots.find(lotId);
        if (found.isEmpty()) return Optional.empty();
        LotRef lot = found.get();
        LocalDate today = LocalDate.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        for (CheckKind kind : KINDS) {
            Optional<PackCheck> latest = store.latest(lotId, kind.checkType());
            if (latest.isPresent() && latest.get().blocking()) {
                return Optional.of("Pack-out check " + kind.checkType() + " is blocking (" + latest.get().flagCodes()
                        + "); record a passing check first");
            }
            if (latest.isEmpty() && requiredInAnyHoldingFactory(lot, kind.ruleCode(), today)) {
                return Optional.of("A " + kind.checkType() + " check is required before this lot can be released");
            }
        }
        return Optional.empty();
    }

    private boolean requiredInAnyHoldingFactory(LotRef lot, String ruleCode, LocalDate today) {
        for (UUID factory : lot.factoryIds()) {
            Optional<ProcessProfile> p = profiles.resolveActive(factory, ruleCode, lot.itemId(), today);
            if (p.isPresent() && p.get().getItemId() != null) return true;
        }
        return false;
    }
}
