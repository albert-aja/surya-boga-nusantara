package com.sbn.compliance;

import com.sbn.platform.audit.AuditService;
import com.sbn.platform.audit.AuditablePrincipal;
import com.sbn.platform.idempotency.IdempotencyService;
import com.sbn.platform.web.NotFoundException;
import com.sbn.platform.scope.ScopeGuard;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/compliance")
class ComplianceController {

    private static final String MANAGE = "HALAL_MANAGE";

    private final HalalCertificateService service;
    private final ScopeGuard scope;
    private final AuditService audit;
    private final LotHoldOverrideService overrides;
    private final IdempotencyService idempotency;
    private final ReleaseRuleService releaseRules;
    private final com.sbn.inventory.LotStatusService lotStatuses;
    private final com.sbn.inventory.LotQuery lots;

    ComplianceController(HalalCertificateService service, ScopeGuard scope, AuditService audit,
                         LotHoldOverrideService overrides, IdempotencyService idempotency, ReleaseRuleService releaseRules,
                         com.sbn.inventory.LotStatusService lotStatuses, com.sbn.inventory.LotQuery lots) {
        this.service = service;
        this.scope = scope;
        this.audit = audit;
        this.overrides = overrides;
        this.idempotency = idempotency;
        this.releaseRules = releaseRules;
        this.lotStatuses = lotStatuses;
        this.lots = lots;
    }

    @GetMapping("/halal-certificates")
    @PreAuthorize("hasAuthority('HALAL_VIEW')")
    List<CertResponse> list(@RequestParam(required = false) UUID supplierId) {
        return service.list(supplierId).stream().map(CertResponse::of).toList();
    }

    @PostMapping("/halal-certificates")
    @PreAuthorize("hasAuthority('HALAL_MANAGE')")
    ResponseEntity<CertResponse> create(@Valid @RequestBody CertRequest req) {
        requireOrgWide();
        CertResponse res = CertResponse.of(service.create(req));
        audit.record("HALAL_CERT_CREATED", "halal_certificate", res.id(), null, null, res);
        return ResponseEntity.status(201).body(res);
    }

    @PostMapping("/halal-certificates/{id}/revoke")
    @PreAuthorize("hasAuthority('HALAL_MANAGE')")
    CertResponse revoke(@PathVariable UUID id) {
        requireOrgWide();
        CertResponse res = CertResponse.of(service.revoke(id));
        audit.record("HALAL_CERT_REVOKED", "halal_certificate", id, null, null, res);
        return res;
    }

    @GetMapping("/items/{itemId}")
    @PreAuthorize("hasAuthority('HALAL_VIEW')")
    ItemFlagResponse getItem(@PathVariable UUID itemId) {
        return new ItemFlagResponse(itemId, service.isHalalRequired(itemId));
    }

    @PutMapping("/items/{itemId}")
    @PreAuthorize("hasAuthority('HALAL_MANAGE')")
    ItemFlagResponse setItem(@PathVariable UUID itemId, @RequestBody ItemFlagRequest req) {
        requireOrgWide();
        service.setHalalRequired(itemId, req.halalRequired());
        ItemFlagResponse res = new ItemFlagResponse(itemId, req.halalRequired());
        audit.record("ITEM_HALAL_FLAG_SET", "item_compliance", itemId, null, null, res);
        return res;
    }

    @GetMapping("/items/{itemId}/release-rules")
    @PreAuthorize("hasAuthority('HALAL_VIEW')")
    ReleaseRulesResponse getReleaseRules(@PathVariable UUID itemId) {
        return ReleaseRulesResponse.of(itemId, releaseRules.find(itemId).orElse(null));
    }

    @PutMapping("/items/{itemId}/release-rules")
    @PreAuthorize("hasAuthority('HALAL_MANAGE')")
    ReleaseRulesResponse setReleaseRules(@PathVariable UUID itemId, @RequestBody ReleaseRulesRequest req) {
        requireOrgWide();
        ReleaseRulesResponse res = ReleaseRulesResponse.of(itemId, releaseRules.save(itemId, req.bpomRequired(),
                req.qaReleaseRequired(), req.bpomRegNo(), req.batchCodePattern(),
                req.bpomValidFrom(), req.bpomValidUntil()));
        audit.record("ITEM_RELEASE_RULES_SET", "item_release_rule", itemId, null, null, res);
        return res;
    }

    /** Corrects a lot that was booked without a production date, which BPOM release needs. */
    @PostMapping("/lots/{lotId}/production-date")
    @PreAuthorize("hasAuthority('HALAL_OVERRIDE')")
    @org.springframework.transaction.annotation.Transactional
    void recordProductionDate(@PathVariable UUID lotId, @Valid @RequestBody ProductionDateRequest req) {
        if (!scope.can("HALAL_OVERRIDE", req.factoryId()) || !lots.factoriesEverHolding(lotId).contains(req.factoryId())) {
            throw new NotFoundException("Lot not found");
        }
        lotStatuses.recordProductionDate(lotId, req.factoryId(), req.manufacturedAt(), req.reason().trim());
    }

    @GetMapping("/lot-holds")
    @PreAuthorize("hasAuthority('HALAL_VIEW')")
    List<LotHoldResponse> holds(@RequestParam UUID factoryId, @RequestParam(required = false) String status) {
        if (!scope.can("HALAL_VIEW", factoryId)) throw new NotFoundException("Factory not found");
        return overrides.list(factoryId, status).stream().map(LotHoldResponse::of).toList();
    }

    @PostMapping("/lot-holds/{lotId}/override")
    @PreAuthorize("hasAuthority('HALAL_OVERRIDE')")
    ResponseEntity<LotHoldResponse> override(@PathVariable UUID lotId, @RequestHeader("Idempotency-Key") UUID key,
                                             @Valid @RequestBody OverrideRequest req) {
        if (!scope.can("HALAL_OVERRIDE", overrides.find(lotId).factoryId())) throw new NotFoundException("No compliance hold for this lot");
        return idempotency.execute("halal.override", key, req, 200, "lot_hold", LotHoldResponse::id, LotHoldResponse.class, () -> {
            LotHoldResponse res = LotHoldResponse.of(overrides.override(lotId, currentStaff(), req.reason()));
            audit.record("OPEN".equals(res.status()) ? "HALAL_HOLD_OVERRIDE_REQUESTED" : "HALAL_HOLD_OVERRIDDEN", "lot_hold", res.id(), res.factoryId(), null, res);
            return res;
        });
    }

    private static UUID currentStaff() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuditablePrincipal p) return p.auditId();
        throw new AccessDeniedException("Not authenticated");
    }

    private void requireOrgWide() {
        if (!scope.current().isOrgWide(MANAGE)) throw new AccessDeniedException("Org-wide " + MANAGE + " is required");
    }
}
