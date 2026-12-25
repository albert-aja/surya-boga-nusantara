package com.sbn.engine;

import com.sbn.engine.core.Rule;
import com.sbn.engine.core.RuleResult;
import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProfileLookup;
import com.sbn.engine.trace.CalculationTrace;
import com.sbn.engine.trace.CalculationTraceRepository;
import com.sbn.platform.audit.AuditablePrincipal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Runs a pure rule against an explicit profile and appends the CalculationTrace. */
@Service
public class RuleRunner {

    private final ProfileLookup profiles;
    private final CalculationTraceRepository traces;
    private final Clock clock;
    private final JsonMapper json;

    public RuleRunner(ProfileLookup profiles, CalculationTraceRepository traces, Clock clock, JsonMapper json) {
        this.profiles = profiles;
        this.traces = traces;
        this.clock = clock;
        this.json = json;
    }

    @Transactional
    public <I> CalculationTrace run(Rule<I> rule, UUID profileId, I input, Instant deviceTime, TraceContext ctx) {
        ProcessProfile profile = profiles.get(profileId);
        if (!profile.getRuleCode().equals(rule.code())) {
            throw new IllegalArgumentException("Rule " + rule.code() + " does not match profile rule "
                    + profile.getRuleCode());
        }
        if (!profile.getFactoryId().equals(ctx.factoryId())) {
            throw new IllegalArgumentException("Profile factory does not match the trace factory");
        }
        RuleResult result = rule.evaluate(input, profile.getParams());

        CalculationTrace t = new CalculationTrace();
        t.setId(UUID.randomUUID());
        t.setFactoryId(ctx.factoryId());
        t.setRuleCode(rule.code());
        t.setProfileId(profile.getId());
        t.setProfileVersion(profile.getVersion());
        t.setSubjectType(ctx.subjectType());
        t.setSubjectId(ctx.subjectId());
        t.setInputsJson(json.writeValueAsString(input));
        t.setStepsJson(json.writeValueAsString(result.steps()));
        t.setMetricsJson(json.writeValueAsString(result.metrics()));
        t.setFlagsJson(json.writeValueAsString(result.flags()));
        t.setCostImpact(ctx.costImpact());
        t.setCostCurrency(ctx.costCurrency());
        t.setDeviceTime(deviceTime);
        t.setServerReceivedAt(clock.instant());
        t.setCreatedBy(currentActor());
        traces.insert(t);
        return t;
    }

    /** The signed-in staff member, or null for a run with no user (a scheduled job). */
    private static UUID currentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof AuditablePrincipal p ? p.auditId() : null;
    }
}
