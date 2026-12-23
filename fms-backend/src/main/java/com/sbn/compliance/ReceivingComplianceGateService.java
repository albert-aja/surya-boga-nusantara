package com.sbn.compliance;

import com.sbn.engine.RuleRunner;
import com.sbn.engine.TraceContext;
import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProcessProfileService;
import com.sbn.engine.rules.HalalCertInput;
import com.sbn.engine.rules.HalalCertRule;
import com.sbn.engine.trace.CalculationTrace;
import com.sbn.platform.compliance.ComplianceDecision;
import com.sbn.platform.compliance.ReceivingComplianceGate;
import com.sbn.platform.web.BusinessRuleException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Halal certificate gate for received lots: runs the engine rule against the active profile and records a trace. */
@Service
class ReceivingComplianceGateService implements ReceivingComplianceGate {

    private final HalalCertificateService certs;
    private final ProcessProfileService profiles;
    private final RuleRunner runner;
    private final LotHoldService holds;
    private final JsonMapper json;
    private final Clock clock;
    private final HalalCertRule rule = new HalalCertRule();

    ReceivingComplianceGateService(HalalCertificateService certs, ProcessProfileService profiles, RuleRunner runner,
                                   LotHoldService holds, JsonMapper json, Clock clock) {
        this.certs = certs;
        this.profiles = profiles;
        this.runner = runner;
        this.holds = holds;
        this.json = json;
        this.clock = clock;
    }

    @Override
    @Transactional
    public ComplianceDecision check(UUID factoryId, UUID itemId, UUID supplierId, UUID receiptLineId, LocalDate receiptDate) {
        if (!certs.isHalalRequired(itemId)) return ComplianceDecision.ok();
        ProcessProfile profile = profiles.resolveActive(factoryId, rule.code(), itemId, receiptDate)
                .orElseThrow(() -> new BusinessRuleException("HALAL_PROFILE_MISSING",
                        "No active " + rule.code() + " profile for this factory; activate one before receiving Halal items"));
        HalalCertInput input = new HalalCertInput(receiptDate, certs.activeCertWindows(supplierId, itemId));
        CalculationTrace trace;
        try {
            trace = runner.run(rule, profile.getId(), input, Instant.now(clock),
                    new TraceContext(factoryId, "RECEIPT_LINE", receiptLineId, null, null));
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("PROFILE_PARAMS_INVALID", "Halal gate profile is misconfigured: " + e.getMessage());
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> flags = json.readValue(trace.getFlagsJson(), List.class);
        List<String> codes = new ArrayList<>();
        boolean blocked = false;
        for (Map<String, Object> f : flags) {
            codes.add(String.valueOf(f.get("code")));
            if ("BLOCK".equals(f.get("severity"))) blocked = true;
        }
        return new ComplianceDecision(blocked, codes, trace.getId());
    }

    @Override
    @Transactional
    public void openHold(UUID factoryId, UUID lotId, UUID receiptLineId, ComplianceDecision decision) {
        if (decision.blocked()) holds.open(factoryId, lotId, receiptLineId, decision);
    }
}
