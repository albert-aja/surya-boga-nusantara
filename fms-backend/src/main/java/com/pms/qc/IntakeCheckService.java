package com.pms.qc;

import com.pms.engine.RuleRunner;
import com.pms.engine.TraceContext;
import com.pms.engine.core.Rule;
import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProcessProfileService;
import com.pms.engine.rules.AqlInput;
import com.pms.engine.rules.AqlSamplingRule;
import com.pms.engine.rules.WaterActivityInput;
import com.pms.engine.rules.WaterActivityRule;
import com.pms.engine.trace.CalculationTrace;
import com.pms.platform.web.BusinessRuleException;
import com.pms.platform.web.ConflictException;
import com.pms.platform.web.NotFoundException;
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

/** Runs AQL and water-activity rules on an open incoming inspection and stores the result with its trace. */
@Service
class IntakeCheckService {

    private final InspectionLookup lookup;
    private final IntakeCheckStore store;
    private final ProcessProfileService profiles;
    private final RuleRunner runner;
    private final JsonMapper json;
    private final Clock clock;
    private final AqlSamplingRule aql = new AqlSamplingRule();
    private final WaterActivityRule water = new WaterActivityRule();

    IntakeCheckService(InspectionLookup lookup, IntakeCheckStore store, ProcessProfileService profiles,
                       RuleRunner runner, JsonMapper json, Clock clock) {
        this.lookup = lookup;
        this.store = store;
        this.profiles = profiles;
        this.runner = runner;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    InspectionCheck runAql(UUID inspectionId, AqlInput input, Instant deviceTime) {
        return run(inspectionId, aql, input, deviceTime);
    }

    @Transactional
    InspectionCheck runWaterActivity(UUID inspectionId, WaterActivityInput input, Instant deviceTime) {
        return run(inspectionId, water, input, deviceTime);
    }

    @Transactional(readOnly = true)
    List<InspectionCheck> list(UUID inspectionId) {
        return store.list(inspectionId);
    }

    private <I> InspectionCheck run(UUID inspectionId, Rule<I> rule, I input, Instant deviceTime) {
        InspectionRef ref = lookup.find(inspectionId).orElseThrow(() -> new NotFoundException("Inspection not found"));
        if (!"OPEN".equals(ref.status())) {
            throw new ConflictException("Checks can only be added to an OPEN inspection");
        }
        LocalDate today = LocalDate.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        ProcessProfile profile;
        try {
            profile = profiles.getFor(ref.factoryId(), rule.code(), ref.itemId(), today);
        } catch (IllegalStateException e) {
            throw new BusinessRuleException("PROFILE_MISSING", e.getMessage());
        }
        boolean hasLot = ref.lotId() != null;
        CalculationTrace trace;
        try {
            trace = runner.run(rule, profile.getId(), input, deviceTime,
                    new TraceContext(ref.factoryId(), hasLot ? "LOT" : "RECEIPT_LINE", hasLot ? ref.lotId() : ref.subjectId(), null, null));
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("RULE_INPUT_INVALID", e.getMessage());
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> flags = json.readValue(trace.getFlagsJson(), List.class);
        List<String> codes = new ArrayList<>();
        boolean blocking = false;
        for (Map<String, Object> f : flags) {
            codes.add(String.valueOf(f.get("code")));
            if ("BLOCK".equals(f.get("severity"))) blocking = true;
        }
        InspectionCheck check = new InspectionCheck(UUID.randomUUID(), inspectionId, rule.code(), trace.getId(),
                String.join(",", codes), blocking);
        store.insert(check);
        return check;
    }
}
