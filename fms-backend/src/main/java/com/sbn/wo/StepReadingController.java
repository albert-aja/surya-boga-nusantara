package com.sbn.wo;

import com.sbn.platform.audit.AuditablePrincipal;
import com.sbn.platform.idempotency.IdempotencyService;
import com.sbn.platform.scope.ScopeGuard;
import com.sbn.platform.web.NotFoundException;
import jakarta.validation.Valid;
import java.util.List;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/work-orders/{id}/operations/{seq}")
class StepReadingController {

    private final StepReadingService service;
    private final WorkOrderLookup lookup;
    private final ScopeGuard scope;
    private final IdempotencyService idempotency;

    StepReadingController(StepReadingService service, WorkOrderLookup lookup, ScopeGuard scope, IdempotencyService idempotency) {
        this.service = service;
        this.lookup = lookup;
        this.scope = scope;
        this.idempotency = idempotency;
    }

    @PostMapping("/weights")
    @PreAuthorize("hasAuthority('WO_EXECUTE')")
    ResponseEntity<WeightResponse> addWeight(@PathVariable UUID id, @PathVariable int seq,
                                             @RequestHeader("Idempotency-Key") UUID key,
                                             @Valid @RequestBody WeightRequest req) {
        requireScope(id, "WO_EXECUTE");
        return idempotency.execute("wo.weight.add", key,
                java.util.Map.of("woId", id, "seq", seq, "weightKg", req.weightKg(), "measuredAt", req.measuredAt()),
                201, "wo_weight_reading", WeightResponse::readingId, WeightResponse.class, () -> {
            StepReadingStore.WeightRow r = service.addWeight(id, seq, req.weightKg(), req.measuredAt(), currentStaff());
            return new WeightResponse(r.id(), id, seq, r.at(), r.kg());
        });
    }

    @PostMapping("/moisture-check")
    @PreAuthorize("hasAuthority('WO_EXECUTE')")
    ResponseEntity<StepCheckResponse> moistureCheck(@PathVariable UUID id, @PathVariable int seq,
                                                    @Valid @RequestBody MoistureCheckRequest req) {
        requireScope(id, "WO_EXECUTE");
        return ResponseEntity.status(201).body(StepCheckResponse.of(service.runMoistureCheck(id, seq, req.deviceTime())));
    }

    @GetMapping("/checks")
    @PreAuthorize("hasAuthority('WO_VIEW')")
    List<StepCheckResponse> checks(@PathVariable UUID id, @PathVariable int seq) {
        requireScope(id, "WO_VIEW");
        return service.checks(id, seq).stream().map(StepCheckResponse::of).toList();
    }

    private void requireScope(UUID woId, String permission) {
        WorkOrderRef ref = lookup.find(woId).orElseThrow(() -> new NotFoundException("Work order not found"));
        if (!scope.can(permission, ref.factoryId())) throw new NotFoundException("Work order not found");
    }

    private static UUID currentStaff() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuditablePrincipal p) return p.auditId();
        throw new AccessDeniedException("Not authenticated");
    }
}
