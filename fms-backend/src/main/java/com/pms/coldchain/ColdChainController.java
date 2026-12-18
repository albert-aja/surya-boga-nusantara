package com.pms.coldchain;

import com.pms.platform.audit.AuditablePrincipal;
import com.pms.platform.idempotency.IdempotencyService;
import com.pms.platform.scope.ScopeGuard;
import com.pms.platform.web.NotFoundException;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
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
@RequestMapping("/api/v1/cold-chain")
class ColdChainController {

    private final ReadingService readings;
    private final ScopeGuard scope;
    private final IdempotencyService idempotency;
    private final LotShelfLifeService shelfLife;

    ColdChainController(ReadingService readings, ScopeGuard scope, IdempotencyService idempotency, LotShelfLifeService shelfLife) {
        this.readings = readings;
        this.scope = scope;
        this.idempotency = idempotency;
        this.shelfLife = shelfLife;
    }

    @PostMapping("/warehouses/{warehouseId}/readings")
    @PreAuthorize("hasAuthority('COLD_RECORD')")
    ResponseEntity<ReadingResponse> addReading(@PathVariable UUID warehouseId, @RequestHeader("Idempotency-Key") UUID key,
                                               @Valid @RequestBody ReadingRequest req) {
        requireScope("COLD_RECORD", req.factoryId(), warehouseId);
        return idempotency.execute("cold.reading.add", key, Map.of("warehouseId", warehouseId, "req", req), 201, "zone_reading",
                ReadingResponse::id, ReadingResponse.class,
                () -> ReadingResponse.of(readings.add(warehouseId, req.measuredAt(), req.tempC(), currentStaff())));
    }

    @GetMapping("/warehouses/{warehouseId}/readings")
    @PreAuthorize("hasAuthority('COLD_VIEW')")
    List<ReadingResponse> listReadings(@PathVariable UUID warehouseId, @RequestParam UUID factoryId,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        requireScope("COLD_VIEW", factoryId, warehouseId);
        return readings.list(warehouseId, from, to).stream().map(ReadingResponse::of).toList();
    }

    @GetMapping("/fefo")
    @PreAuthorize("hasAuthority('COLD_VIEW')")
    LotShelfLifeService.FefoResult fefo(@RequestParam UUID factoryId, @RequestParam UUID warehouseId, @RequestParam UUID itemId) {
        requireScope("COLD_VIEW", factoryId, warehouseId);
        return shelfLife.fefo(factoryId, warehouseId, itemId);
    }

    @PostMapping("/lots/{lotId}/assessment")
    @PreAuthorize("hasAuthority('COLD_RECORD')")
    ResponseEntity<LotShelfLifeService.Assessment> assess(@PathVariable UUID lotId, @RequestHeader("Idempotency-Key") UUID key,
                                                          @Valid @RequestBody AssessmentRequest req) {
        requireScope("COLD_RECORD", req.factoryId(), req.warehouseId());
        return idempotency.execute("cold.assessment", key, Map.of("lotId", lotId, "req", req), 201, "calculation_trace",
                LotShelfLifeService.Assessment::traceId, LotShelfLifeService.Assessment.class,
                () -> shelfLife.assess(req.factoryId(), req.warehouseId(), lotId, req.deviceTime(), currentStaff()));
    }

    private void requireScope(String permission, UUID factoryId, UUID warehouseId) {
        if (!scope.canWarehouse(permission, factoryId, warehouseId)) throw new NotFoundException("Warehouse not found");
    }

    private static UUID currentStaff() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuditablePrincipal p) return p.auditId();
        throw new AccessDeniedException("Not authenticated");
    }
}
