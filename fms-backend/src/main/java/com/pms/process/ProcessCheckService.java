package com.pms.process;

import com.pms.engine.RuleRunner;
import com.pms.engine.TraceContext;
import com.pms.engine.core.Rule;
import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProcessProfileService;
import com.pms.engine.trace.CalculationTrace;
import com.pms.engine.trace.CalculationTraceReader;
import com.pms.platform.web.BusinessRuleException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs a registered process rule on a JSON-shaped input against the active profile and appends the CalculationTrace.
 * The subject (work order, lot, equipment, warehouse or batch) is a reference only: this module owns no tables and does not check it exists.
 */
@Service
class ProcessCheckService {

    static final Set<String> SUBJECT_TYPES = Set.of("WORK_ORDER", "LOT", "EQUIPMENT", "WAREHOUSE", "BATCH");

    record FlagView(String code, String severity) { }

    record CheckResult(UUID traceId, Map<String, Object> metrics, List<FlagView> flags, boolean blocking) { }

    private final RuleRegistry registry;
    private final ProcessProfileService profiles;
    private final RuleRunner runner;
    private final JsonMapper json;
    private final Clock clock;
    private final CalculationTraceReader reader;
    private final java.util.List<com.pms.platform.process.SubjectItemLookup> subjects;
    /** Strict copy for turning request input into a rule record: a misspelled optional field must not be silently dropped. */
    private final JsonMapper strict;

    ProcessCheckService(RuleRegistry registry, ProcessProfileService profiles, RuleRunner runner, JsonMapper json, Clock clock,
                        CalculationTraceReader reader,
                        java.util.List<com.pms.platform.process.SubjectItemLookup> subjects) {
        this.registry = registry;
        this.profiles = profiles;
        this.runner = runner;
        this.json = json;
        this.clock = clock;
        this.reader = reader;
        this.subjects = subjects;
        this.strict = json.rebuild().enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    }

    @Transactional
    CheckResult run(UUID factoryId, String ruleCode, UUID itemId, String subjectType, UUID subjectId, Instant deviceTime,
                    Map<String, Object> input) {
        RuleRegistry.Binding binding = registry.find(ruleCode)
                .orElseThrow(() -> new BusinessRuleException("UNKNOWN_RULE", "No process rule " + ruleCode));
        if (subjectType == null || !SUBJECT_TYPES.contains(subjectType) || subjectId == null) {
            throw new BusinessRuleException("SUBJECT_INVALID", "subjectType must be one of " + new java.util.TreeSet<>(SUBJECT_TYPES) + " and subjectId is required");
        }
        UUID subjectItem = subjects.stream().filter(s -> s.subjectType().equals(subjectType))
                .findFirst().flatMap(s -> s.itemOf(subjectId)).orElse(null);
        if (itemId != null && subjectItem != null && !itemId.equals(subjectItem)) {
            throw new BusinessRuleException("SUBJECT_ITEM_MISMATCH", "itemId is not the item of this " + subjectType);
        }
        UUID checkedItem = subjectItem != null ? subjectItem : itemId;
        Object typed;
        try {
            if (input == null) throw new IllegalArgumentException("input is required");
            typed = strict.convertValue(input, binding.inputType());
        } catch (RuntimeException e) {
            throw new BusinessRuleException("INPUT_INVALID", "Input does not fit rule " + ruleCode + ": " + e.getMessage());
        }
        ProcessProfile profile;
        try {
            profile = profiles.getFor(factoryId, ruleCode, checkedItem, LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC));
        } catch (IllegalStateException e) {
            throw new BusinessRuleException("PROFILE_MISSING", e.getMessage());
        }
        CalculationTrace trace;
        try {
            trace = runUnchecked(binding.rule(), profile.getId(), typed, deviceTime, new TraceContext(factoryId, subjectType, subjectId, null, null));
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("RULE_INPUT_INVALID", e.getMessage());
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> metrics = json.readValue(trace.getMetricsJson(), Map.class);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> flagMaps = json.readValue(trace.getFlagsJson(), List.class);
        List<FlagView> flags = flagMaps.stream().map(f -> new FlagView(String.valueOf(f.get("code")), String.valueOf(f.get("severity")))).toList();
        return new CheckResult(trace.getId(), metrics, flags, flags.stream().anyMatch(f -> "BLOCK".equals(f.severity())));
    }

    @Transactional(readOnly = true)
    List<TraceResponse> list(UUID factoryId, String subjectType, UUID subjectId, int limit) {
        return reader.forSubject(factoryId, subjectType, subjectId, registry.codes(), Math.max(1, Math.min(100, limit))).stream()
                .map(v -> new TraceResponse(v.id(), v.ruleCode(), v.profileId(), v.profileVersion(), v.subjectType(), v.subjectId(),
                        json.readValue(v.inputsJson(), Object.class), json.readValue(v.metricsJson(), Object.class),
                        json.readValue(v.flagsJson(), Object.class), v.deviceTime(), v.serverReceivedAt()))
                .toList();
    }

    /** Every runnable process rule with its input fields and profile params, sorted by code. */
    List<RuleEntry> catalog() {
        return registry.codes().stream().sorted()
                .map(code -> new RuleEntry(code, RuleInputCatalog.of(registry.find(code).orElseThrow().inputType()),
                        com.pms.engine.profile.RuleParamCatalog.fields(code)))
                .toList();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private CalculationTrace runUnchecked(Rule rule, UUID profileId, Object input, Instant deviceTime, TraceContext ctx) {
        return runner.run(rule, profileId, input, deviceTime, ctx);
    }
}
