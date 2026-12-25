package com.sbn.packing;

import com.sbn.engine.RuleRunner;
import com.sbn.engine.TraceContext;
import com.sbn.engine.core.Rule;
import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProcessProfileService;
import com.sbn.engine.rules.MapGasInput;
import com.sbn.engine.rules.MapGasRule;
import com.sbn.engine.rules.NetWeightInput;
import com.sbn.engine.rules.NetWeightRule;
import com.sbn.engine.trace.CalculationTrace;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.ConflictException;
import com.sbn.platform.web.NotFoundException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Pack-out net weight and MAP checks on a lot, through the engine with a CalculationTrace each. */
@Service
class PackCheckService {

    static final String NET_WEIGHT = "NET_WEIGHT";
    static final String MAP = "MAP";
    static final String PACKAGING_MATCH = "PACKAGING_MATCH";
    private static final Set<String> CHECKABLE = Set.of("QUARANTINE", "EXPIRED");

    private final LotLookup lots;
    private final PackCheckStore store;
    private final ProcessProfileService profiles;
    private final RuleRunner runner;
    private final JsonMapper json;
    private final Clock clock;
    private final NetWeightRule netWeight = new NetWeightRule();
    private final MapGasRule mapGas = new MapGasRule();

    PackCheckService(LotLookup lots, PackCheckStore store, ProcessProfileService profiles, RuleRunner runner,
                     JsonMapper json, Clock clock) {
        this.lots = lots;
        this.store = store;
        this.profiles = profiles;
        this.runner = runner;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    PackCheck runNetWeight(UUID factoryId, UUID lotId, List<BigDecimal> sampleWeightsG, BigDecimal unitsInLot,
                           Instant deviceTime, UUID by) {
        return run(factoryId, lotId, NET_WEIGHT, netWeight, new NetWeightInput(sampleWeightsG, unitsInLot), deviceTime, by);
    }

    @Transactional
    PackCheck runMap(UUID factoryId, UUID lotId, BigDecimal o2Pct, BigDecimal co2Pct, Boolean sealTestPassed,
                     Instant deviceTime, UUID by) {
        return run(factoryId, lotId, MAP, mapGas, new MapGasInput(o2Pct, co2Pct, sealTestPassed), deviceTime, by);
    }

    @Transactional(readOnly = true)
    List<PackCheck> checks(UUID lotId) {
        return store.forLot(lotId);
    }

    private <I> PackCheck run(UUID factoryId, UUID lotId, String type, Rule<I> rule, I input, Instant deviceTime, UUID by) {
        LotRef lot = checkable(factoryId, lotId);
        LocalDate today = LocalDate.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        ProcessProfile profile;
        try {
            profile = profiles.getFor(factoryId, rule.code(), lot.itemId(), today);
        } catch (IllegalStateException e) {
            throw new BusinessRuleException("PROFILE_MISSING", e.getMessage());
        }
        return record(factoryId, lot, type, rule, profile.getId(), input, deviceTime, by);
    }

    /** The lot, when a pack-out check may be recorded on it in this factory. */
    LotRef checkable(UUID factoryId, UUID lotId) {
        LotRef lot = lots.find(lotId).orElseThrow(() -> new NotFoundException("Lot not found"));
        if (!lot.factoryIds().contains(factoryId)) throw new NotFoundException("Lot not found");
        if (!CHECKABLE.contains(lot.status())) {
            throw new ConflictException("Pack-out checks can only be recorded on a QUARANTINE lot, before release (status is " + lot.status() + ")");
        }
        return lot;
    }

    /** Runs the rule against the profile, and stores the check with its trace. */
    <I> PackCheck record(UUID factoryId, LotRef lot, String type, Rule<I> rule, UUID profileId, I input, Instant deviceTime, UUID by) {
        UUID lotId = lot.lotId();
        CalculationTrace trace;
        try {
            trace = runner.run(rule, profileId, input, deviceTime, new TraceContext(factoryId, "LOT", lotId, null, null));
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("RULE_INPUT_INVALID", e.getMessage());
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> flags = json.readValue(trace.getFlagsJson(), List.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> metrics = json.readValue(trace.getMetricsJson(), Map.class);
        List<String> codes = new ArrayList<>();
        boolean blocking = false;
        for (Map<String, Object> f : flags) {
            codes.add(String.valueOf(f.get("code")));
            if ("BLOCK".equals(f.get("severity"))) blocking = true;
        }
        PackCheck stored = new PackCheck(UUID.randomUUID(), factoryId, lotId, lot.itemId(), type, trace.getId(),
                String.join(",", codes), blocking, Instant.now(clock), null);
        store.insert(stored, by);
        return new PackCheck(stored.id(), factoryId, lotId, lot.itemId(), type, trace.getId(), stored.flagCodes(), blocking,
                stored.createdAt(), metrics);
    }
}
