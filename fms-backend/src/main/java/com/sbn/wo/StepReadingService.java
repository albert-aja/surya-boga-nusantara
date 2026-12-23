package com.sbn.wo;

import com.sbn.engine.RuleRunner;
import com.sbn.engine.TraceContext;
import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProcessProfileService;
import com.sbn.engine.rules.MoistureCurveRule;
import com.sbn.engine.rules.MoistureInput;
import com.sbn.engine.rules.WeightPoint;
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
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Weight readings during a work-order operation, and the engine moisture check built on them. */
@Service
class StepReadingService {

    private final WorkOrderLookup lookup;
    private final StepReadingStore store;
    private final ProcessProfileService profiles;
    private final RuleRunner runner;
    private final JsonMapper json;
    private final Clock clock;
    private static final java.time.Duration MAX_CLOCK_DRIFT = java.time.Duration.ofMinutes(5);

    private final MoistureCurveRule rule = new MoistureCurveRule();

    StepReadingService(WorkOrderLookup lookup, StepReadingStore store, ProcessProfileService profiles,
                       RuleRunner runner, JsonMapper json, Clock clock) {
        this.lookup = lookup;
        this.store = store;
        this.profiles = profiles;
        this.runner = runner;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    StepReadingStore.WeightRow addWeight(UUID woId, int seq, BigDecimal kg, Instant at, UUID by) {
        WorkOrderRef wo = require(woId, seq);
        if (!"IN_PROGRESS".equals(wo.status())) {
            throw new ConflictException("Readings can only be recorded while the work order is IN_PROGRESS");
        }
        if (at.isAfter(Instant.now(clock).plus(MAX_CLOCK_DRIFT))) {
            throw new BusinessRuleException("READING_IN_FUTURE", "The reading time is in the future; check the device clock");
        }
        List<StepReadingStore.WeightRow> existing = store.weights(woId, seq);
        if (!existing.isEmpty()) {
            StepReadingStore.WeightRow last = existing.get(existing.size() - 1);
            if (!at.isAfter(last.at())) {
                throw new BusinessRuleException("READING_OUT_OF_ORDER", "A reading must be later than the previous one (" + last.at() + ")");
            }
            if (kg.compareTo(existing.get(0).kg()) > 0) {
                throw new BusinessRuleException("WEIGHT_RISES", "Weight must not rise above the first reading (" + existing.get(0).kg() + " kg)");
            }
        }
        UUID id = store.insertWeight(woId, seq, at, kg, by);
        return new StepReadingStore.WeightRow(id, at, kg);
    }

    @Transactional
    StepReadingStore.StepCheck runMoistureCheck(UUID woId, int seq, Instant deviceTime) {
        WorkOrderRef wo = require(woId, seq);
        if (!"IN_PROGRESS".equals(wo.status())) {
            throw new ConflictException("Checks can only be run while the work order is IN_PROGRESS");
        }
        List<StepReadingStore.WeightRow> rows = store.weights(woId, seq);
        if (rows.isEmpty()) {
            throw new BusinessRuleException("NO_READINGS", "Record at least one weight reading first");
        }
        LocalDate today = LocalDate.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        ProcessProfile profile;
        try {
            profile = profiles.getFor(wo.factoryId(), rule.code(), wo.itemId(), today);
        } catch (IllegalStateException e) {
            throw new BusinessRuleException("PROFILE_MISSING", e.getMessage());
        }
        List<WeightPoint> points = rows.stream().map(r -> new WeightPoint(r.at(), r.kg())).toList();
        CalculationTrace trace;
        try {
            trace = runner.run(rule, profile.getId(), new MoistureInput(points), deviceTime,
                    new TraceContext(wo.factoryId(), "WO_OPERATION", woId, null, null));
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("RULE_INPUT_INVALID", e.getMessage());
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> flags = json.readValue(trace.getFlagsJson(), List.class);
        List<String> codes = new ArrayList<>();
        for (Map<String, Object> f : flags) codes.add(String.valueOf(f.get("code")));
        StepReadingStore.StepCheck check = new StepReadingStore.StepCheck(UUID.randomUUID(), woId, seq, rule.code(),
                trace.getId(), String.join(",", codes), null);
        store.insertCheck(check);
        @SuppressWarnings("unchecked")
        Map<String, Object> metrics = json.readValue(trace.getMetricsJson(), Map.class);
        return new StepReadingStore.StepCheck(check.id(), woId, seq, check.ruleCode(), check.traceId(), check.flagCodes(), metrics);
    }

    @Transactional(readOnly = true)
    List<StepReadingStore.StepCheck> checks(UUID woId, int seq) {
        require(woId, seq);
        return store.checks(woId, seq);
    }

    private WorkOrderRef require(UUID woId, int seq) {
        WorkOrderRef wo = lookup.find(woId).orElseThrow(() -> new NotFoundException("Work order not found"));
        if (!wo.operationSeqs().contains(seq)) throw new NotFoundException("Operation not found on this work order");
        return wo;
    }
}
