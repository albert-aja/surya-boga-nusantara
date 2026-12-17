package com.pms.engine;

import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProfileLookup;
import com.pms.engine.rules.AqlInput;
import com.pms.engine.rules.AqlSamplingRule;
import com.pms.engine.trace.CalculationTrace;
import com.pms.platform.scope.ScopeGuard;
import com.pms.platform.web.BusinessRuleException;
import com.pms.platform.web.NotFoundException;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Runs rules for authenticated callers: checks factory scope and profile, then delegates to the runner. */
@Service
class EngineRunService {

    private static final String RUN = "ENGINE_RUN";

    private final RuleRunner runner;
    private final ProfileLookup profiles;
    private final ScopeGuard scope;
    private final JsonMapper json;
    private final AqlSamplingRule aql = new AqlSamplingRule();

    EngineRunService(RuleRunner runner, ProfileLookup profiles, ScopeGuard scope, JsonMapper json) {
        this.runner = runner;
        this.profiles = profiles;
        this.scope = scope;
        this.json = json;
    }

    @Transactional
    AqlRunResponse runAql(AqlRunRequest req) {
        if (!scope.can(RUN, req.factoryId())) {
            throw new NotFoundException("Factory not found");
        }
        ProcessProfile profile;
        try {
            profile = profiles.get(req.profileId());
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new BusinessRuleException("PROFILE_NOT_USABLE", e.getMessage());
        }
        if (!profile.getFactoryId().equals(req.factoryId())) {
            throw new BusinessRuleException("PROFILE_FACTORY_MISMATCH", "Profile belongs to another factory");
        }
        CalculationTrace trace;
        try {
            trace = runner.run(aql, req.profileId(), new AqlInput(req.sampleSize(), req.defectiveUnits()),
                    req.deviceTime(), new TraceContext(req.factoryId(), "LOT", req.subjectId(), null, null));
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("RULE_INPUT_INVALID", e.getMessage());
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> metrics = json.readValue(trace.getMetricsJson(), Map.class);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> flags = json.readValue(trace.getFlagsJson(), List.class);
        return new AqlRunResponse(trace.getId(), metrics, flags);
    }
}
