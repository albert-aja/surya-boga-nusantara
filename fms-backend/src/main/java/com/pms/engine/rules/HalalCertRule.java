package com.pms.engine.rules;

import com.pms.engine.core.Flag;
import com.pms.engine.core.Rule;
import com.pms.engine.core.RuleParams;
import com.pms.engine.core.RuleResult;
import com.pms.engine.core.Severity;
import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Halal certificate gate at receiving: is there a certificate covering the receipt date? */
public class HalalCertRule implements Rule<HalalCertInput> {

    @Override
    public String code() {
        return "HALAL_CERT_GATE";
    }

    @Override
    public RuleResult evaluate(HalalCertInput in, Map<String, Object> params) {
        BigDecimal soonDays = RuleParams.number(params, "expiringSoonDays");
        if (in.onDate() == null || in.certs() == null) {
            throw new IllegalArgumentException("onDate and certs are required");
        }
        for (CertWindow c : in.certs()) {
            if (c == null || c.validFrom() == null || c.validTo() == null || c.validTo().isBefore(c.validFrom())) {
                throw new IllegalArgumentException("every certificate needs validFrom <= validTo");
            }
        }
        if (in.certs().isEmpty()) {
            return new RuleResult(Map.of(), List.of(new Flag("HALAL_CERT_MISSING", Severity.BLOCK)),
                    List.of("no Halal certificate on file"));
        }
        CertWindow best = null;
        for (CertWindow c : in.certs()) {
            boolean covers = !in.onDate().isBefore(c.validFrom()) && !in.onDate().isAfter(c.validTo());
            if (covers && (best == null || c.validTo().isAfter(best.validTo()))) best = c;
        }
        if (best == null) {
            return new RuleResult(Map.of(), List.of(new Flag("HALAL_CERT_EXPIRED", Severity.BLOCK)),
                    List.of("no certificate covers " + in.onDate()));
        }
        long days = ChronoUnit.DAYS.between(in.onDate(), best.validTo());
        List<Flag> flags = new ArrayList<>();
        flags.add(new Flag("HALAL_CERT_VALID", Severity.INFO));
        if (BigDecimal.valueOf(days).compareTo(soonDays) <= 0) {
            flags.add(new Flag("HALAL_CERT_EXPIRING_SOON", Severity.WARN));
        }
        return new RuleResult(Map.of("daysToExpiry", BigDecimal.valueOf(days)), flags,
                List.of("certificate valid until " + best.validTo() + " (" + days + " days)"));
    }
}
