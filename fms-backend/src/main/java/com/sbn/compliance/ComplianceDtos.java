package com.sbn.compliance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;

record CertRequest(@NotNull UUID supplierId, UUID itemId, @NotBlank String certNo, @NotBlank String issuer,
                   @NotNull LocalDate validFrom, @NotNull LocalDate validTo) { }

record CertResponse(UUID id, UUID supplierId, UUID itemId, String certNo, String issuer,
                    LocalDate validFrom, LocalDate validTo, String status) {
    static CertResponse of(HalalCertificate c) {
        return new CertResponse(c.id(), c.supplierId(), c.itemId(), c.certNo(), c.issuer(), c.validFrom(), c.validTo(), c.status());
    }
}

record ItemFlagRequest(boolean halalRequired) { }

record ItemFlagResponse(UUID itemId, boolean halalRequired) { }

record OverrideRequest(@NotBlank String reason) { }

record LotHoldResponse(UUID id, UUID factoryId, UUID lotId, String flagCodes, String status, String overrideReason,
                       UUID overriddenBy, java.time.Instant overriddenAt, UUID overrideRequestedBy) {
    static LotHoldResponse of(LotHold h) {
        return new LotHoldResponse(h.id(), h.factoryId(), h.lotId(), h.flagCodes(), h.status(), h.overrideReason(),
                h.overriddenBy(), h.overriddenAt(), h.overrideRequestedBy());
    }
}

record ProductionDateRequest(@jakarta.validation.constraints.NotNull UUID factoryId,
                             @jakarta.validation.constraints.NotNull java.time.Instant manufacturedAt,
                             @jakarta.validation.constraints.NotBlank String reason) { }

record ReleaseRulesRequest(boolean bpomRequired, boolean qaReleaseRequired, String bpomRegNo, String batchCodePattern,
                           java.time.LocalDate bpomValidFrom, java.time.LocalDate bpomValidUntil) { }

record ReleaseRulesResponse(UUID itemId, boolean bpomRequired, boolean qaReleaseRequired, String bpomRegNo, String batchCodePattern,
                            java.time.LocalDate bpomValidFrom, java.time.LocalDate bpomValidUntil) {
    static ReleaseRulesResponse of(UUID itemId, ReleaseRules r) {
        return r == null ? new ReleaseRulesResponse(itemId, false, false, null, null, null, null)
                : new ReleaseRulesResponse(itemId, r.bpomRequired(), r.qaReleaseRequired(), r.bpomRegNo(), r.batchCodePattern(),
                        r.bpomValidFrom(), r.bpomValidUntil());
    }
}
