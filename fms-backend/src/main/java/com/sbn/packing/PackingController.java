package com.sbn.packing;

import com.sbn.platform.audit.AuditablePrincipal;
import com.sbn.platform.idempotency.IdempotencyService;
import com.sbn.platform.scope.ScopeGuard;
import com.sbn.platform.web.NotFoundException;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/packing/lots/{lotId}")
class PackingController {

    private final PackCheckService checks;
    private final PackagingMatchService packagingMatch;
    private final ScopeGuard scope;
    private final IdempotencyService idempotency;
    private final QaReleaseService qaRelease;
    private final com.sbn.platform.audit.AuditService audit;

    PackingController(PackCheckService checks, ScopeGuard scope, IdempotencyService idempotency, QaReleaseService qaRelease,
                      com.sbn.platform.audit.AuditService audit, PackagingMatchService packagingMatch) {
        this.packagingMatch = packagingMatch;
        this.checks = checks;
        this.scope = scope;
        this.idempotency = idempotency;
        this.qaRelease = qaRelease;
        this.audit = audit;
    }

    @PostMapping("/checks/net-weight")
    @PreAuthorize("hasAuthority('PACK_CHECK')")
    ResponseEntity<PackCheckResponse> netWeight(@PathVariable UUID lotId, @RequestHeader("Idempotency-Key") UUID key,
                                                @Valid @RequestBody NetWeightCheckRequest req) {
        requireScope("PACK_CHECK", req.factoryId());
        return idempotency.execute("packing.check.net-weight", key, Map.of("lotId", lotId, "req", req), 201, "pack_check",
                PackCheckResponse::id, PackCheckResponse.class, () -> PackCheckResponse.of(
                        checks.runNetWeight(req.factoryId(), lotId, req.sampleWeightsG(), req.unitsInLot(), req.deviceTime(), currentStaff())));
    }

    @PostMapping("/checks/map")
    @PreAuthorize("hasAuthority('PACK_CHECK')")
    ResponseEntity<PackCheckResponse> map(@PathVariable UUID lotId, @RequestHeader("Idempotency-Key") UUID key,
                                          @Valid @RequestBody MapCheckRequest req) {
        requireScope("PACK_CHECK", req.factoryId());
        return idempotency.execute("packing.check.map", key, Map.of("lotId", lotId, "req", req), 201, "pack_check",
                PackCheckResponse::id, PackCheckResponse.class, () -> PackCheckResponse.of(
                        checks.runMap(req.factoryId(), lotId, req.o2Pct(), req.co2Pct(), req.sealTestPassed(), req.deviceTime(), currentStaff())));
    }

    @PostMapping("/checks/packaging-match")
    @PreAuthorize("hasAuthority('PACK_CHECK')")
    ResponseEntity<PackCheckResponse> packagingMatch(@PathVariable UUID lotId, @RequestHeader("Idempotency-Key") UUID key,
                                                     @Valid @RequestBody PackagingMatchRequest req) {
        requireScope("PACK_CHECK", req.factoryId());
        return idempotency.execute("packing.check.packaging-match", key, Map.of("lotId", lotId, "req", req), 201, "pack_check",
                PackCheckResponse::id, PackCheckResponse.class,
                () -> PackCheckResponse.of(packagingMatch.run(lotId, req, currentStaff())));
    }

    @GetMapping("/packaging-match")
    @PreAuthorize("hasAnyAuthority('QC_VIEW', 'PACK_CHECK')")
    PackagingMatchView packagingMatchView(@PathVariable UUID lotId, @RequestParam UUID factoryId) {
        if (!scope.can("QC_VIEW", factoryId) && !scope.can("PACK_CHECK", factoryId)) throw new NotFoundException("Lot not found");
        return packagingMatch.view(factoryId, lotId);
    }

    @PostMapping("/qa-release")
    @PreAuthorize("hasAuthority('QA_RELEASE')")
    ResponseEntity<QaReleaseResponse> release(@PathVariable UUID lotId, @RequestHeader("Idempotency-Key") UUID key,
                                              @Valid @RequestBody QaReleaseRequest req) {
        requireScope("QA_RELEASE", req.factoryId());
        return idempotency.execute("packing.qa-release", key, Map.of("lotId", lotId, "req", req), 200, "lot",
                QaReleaseResponse::lotId, QaReleaseResponse.class, () -> {
            LotRef lot = qaRelease.release(req.factoryId(), lotId, req.note(), currentStaff());
            QaReleaseResponse res = new QaReleaseResponse(lot.lotId(), lot.itemId(), lot.status());
            audit.record("LOT_QA_RELEASED", "lot", lotId, req.factoryId(), null, res);
            return res;
        });
    }

    @GetMapping("/qa-release/eligibility")
    @PreAuthorize("hasAuthority('QA_RELEASE')")
    Map<String, List<ReleaseProblem>> eligibility(@PathVariable UUID lotId, @RequestParam UUID factoryId) {
        requireScope("QA_RELEASE", factoryId);
        return Map.of("blockers", qaRelease.eligibility(factoryId, lotId, currentStaff()));
    }

    @GetMapping("/checks")
    @PreAuthorize("hasAuthority('QC_VIEW')")
    List<PackCheckResponse> list(@PathVariable UUID lotId, @RequestParam UUID factoryId) {
        requireScope("QC_VIEW", factoryId);
        return checks.checks(lotId).stream().filter(c -> c.factoryId().equals(factoryId)).map(PackCheckResponse::of).toList();
    }

    private void requireScope(String permission, UUID factoryId) {
        if (!scope.can(permission, factoryId)) throw new NotFoundException("Lot not found");
    }

    private static UUID currentStaff() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuditablePrincipal p) return p.auditId();
        throw new AccessDeniedException("Not authenticated");
    }
}
