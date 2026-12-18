package com.pms.packing;

import com.pms.engine.RuleRunner;
import com.pms.engine.TraceContext;
import com.pms.engine.core.Rule;
import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProcessProfileService;
import com.pms.engine.rules.MapGasInput;
import com.pms.engine.rules.MapGasRule;
import com.pms.engine.rules.NetWeightInput;
import com.pms.engine.rules.NetWeightRule;
import com.pms.engine.trace.CalculationTrace;
import com.pms.platform.web.BusinessRuleException;
import com.pms.platform.web.ConflictException;
import com.pms.platform.web.NotFoundException;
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
        LotRef lot = lots.find(lotId).orElseThrow(() -> new NotFoundException("Lot not found"));
        if (!lot.factoryIds().contains(factoryId)) throw new NotFoundException("Lot not found");
        if (!CHECKABLE.contains(lot.status())) {
            throw new ConflictException("Pack-out checks can only be recorded on a QUARANTINE lot, before release (status is " + lot.status() + ")");
        }
        LocalDate today = LocalDate.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        ProcessProfile profile;
        try {
            profile = profiles.getFor(factoryId, rule.code(), lot.itemId(), today);
        } catch (IllegalStateException e) {
            throw new BusinessRuleException("PROFILE_MISSING", e.getMessage());
        }
        CalculationTrace trace;
        try {
            trace = runner.run(rule, profile.getId(), input, deviceTime, new TraceContext(factoryId, "LOT", lotId, null, null));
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
