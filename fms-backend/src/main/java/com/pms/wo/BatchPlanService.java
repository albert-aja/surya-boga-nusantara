package com.pms.wo;

import com.pms.engine.RuleRunner;
import com.pms.engine.TraceContext;
import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProcessProfileService;
import com.pms.engine.rules.BakersInput;
import com.pms.engine.rules.BakersLine;
import com.pms.engine.rules.BakersPercentRule;
import com.pms.engine.trace.CalculationTrace;
import com.pms.platform.web.BusinessRuleException;
import com.pms.platform.web.ConflictException;
import com.pms.platform.web.NotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Baker's-percentage batch plan for a released work order, from its material requirements. */
@Service
class BatchPlanService {

    private static final Set<String> PLANNABLE = Set.of("RELEASED", "IN_PROGRESS", "ON_HOLD", "COMPLETED", "CLOSED");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final WorkOrderLookup lookup;
    private final RequirementLookup requirements;
    private final MassConverter toKg;
    private final ProcessProfileService profiles;
    private final RuleRunner runner;
    private final JsonMapper json;
    private final Clock clock;
    private final BakersPercentRule rule = new BakersPercentRule();

    BatchPlanService(WorkOrderLookup lookup, RequirementLookup requirements, MassConverter toKg,
                     ProcessProfileService profiles, RuleRunner runner, JsonMapper json, Clock clock) {
        this.lookup = lookup;
        this.requirements = requirements;
        this.toKg = toKg;
        this.profiles = profiles;
        this.runner = runner;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    BatchPlan plan(UUID woId, UUID baseItemId, UUID hydrationItemId, Instant deviceTime) {
        WorkOrderRef wo = lookup.find(woId).orElseThrow(() -> new NotFoundException("Work order not found"));
        if (!PLANNABLE.contains(wo.status())) {
            throw new ConflictException("A batch plan needs a released work order (status is " + wo.status() + ")");
        }
        Map<UUID, String> codes = new LinkedHashMap<>();
        Map<UUID, BigDecimal> kgByItem = new LinkedHashMap<>();
        for (Requirement r : requirements.forWorkOrder(woId)) {
            BigDecimal kg;
            try {
                kg = toKg.toKg(r.itemId(), r.qty(), r.uom());
            } catch (BusinessRuleException e) {
                throw new BusinessRuleException("NOT_A_MASS_UNIT", "Item " + r.itemCode() + " (" + r.uom() + ") cannot be expressed in kg");
            }
            codes.putIfAbsent(r.itemId(), r.itemCode());
            kgByItem.merge(r.itemId(), kg, BigDecimal::add);
        }
        BigDecimal baseKg = kgByItem.get(baseItemId);
        if (baseKg == null || baseKg.signum() <= 0) {
            throw new BusinessRuleException("BASE_ITEM_MISSING", "The base ingredient has no requirement above zero on this work order");
        }
        if (hydrationItemId != null && (hydrationItemId.equals(baseItemId) || !kgByItem.containsKey(hydrationItemId))) {
            throw new BusinessRuleException("HYDRATION_ITEM_MISSING", "The hydration (water) item is not one of the other requirements");
        }
        List<BakersLine> lines = new ArrayList<>();
        for (Map.Entry<UUID, BigDecimal> e : kgByItem.entrySet()) {
            if (e.getKey().equals(baseItemId)) continue;
            lines.add(new BakersLine(e.getKey().toString(), e.getValue().multiply(HUNDRED).divide(baseKg, 4, RoundingMode.HALF_UP)));
        }
        LocalDate today = LocalDate.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        ProcessProfile profile;
        try {
            profile = profiles.getFor(wo.factoryId(), rule.code(), wo.itemId(), today);
        } catch (IllegalStateException e) {
            throw new BusinessRuleException("PROFILE_MISSING", e.getMessage());
        }
        CalculationTrace trace;
        try {
            trace = runner.run(rule, profile.getId(),
                    new BakersInput(baseKg, lines, hydrationItemId == null ? null : hydrationItemId.toString()), deviceTime,
                    new TraceContext(wo.factoryId(), "WORK_ORDER", woId, null, null));
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("RULE_INPUT_INVALID", e.getMessage());
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> metrics = json.readValue(trace.getMetricsJson(), Map.class);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> flags = json.readValue(trace.getFlagsJson(), List.class);
        List<String> flagCodes = new ArrayList<>();
        for (Map<String, Object> f : flags) flagCodes.add(String.valueOf(f.get("code")));

        List<PlanLine> planLines = new ArrayList<>();
        for (Map.Entry<UUID, BigDecimal> e : kgByItem.entrySet()) {
            BigDecimal pct = e.getKey().equals(baseItemId) ? HUNDRED : e.getValue().multiply(HUNDRED).divide(baseKg, 4, RoundingMode.HALF_UP);
            planLines.add(new PlanLine(e.getKey(), codes.get(e.getKey()), e.getValue().setScale(3, RoundingMode.HALF_UP), pct));
        }
        return new BatchPlan(trace.getId(), new BigDecimal(String.valueOf(metrics.get("totalMassKg"))),
                new BigDecimal(String.valueOf(metrics.get("batchesNeeded"))).intValue(), planLines, flagCodes);
    }
}
