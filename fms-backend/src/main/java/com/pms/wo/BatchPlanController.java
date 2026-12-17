package com.pms.wo;

import com.pms.platform.scope.ScopeGuard;
import com.pms.platform.web.NotFoundException;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/work-orders/{id}/batch-plan")
class BatchPlanController {

    private final BatchPlanService service;
    private final WorkOrderLookup lookup;
    private final ScopeGuard scope;

    BatchPlanController(BatchPlanService service, WorkOrderLookup lookup, ScopeGuard scope) {
        this.service = service;
        this.lookup = lookup;
        this.scope = scope;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('WO_VIEW')")
    ResponseEntity<BatchPlan> plan(@PathVariable UUID id, @Valid @RequestBody BatchPlanRequest req) {
        WorkOrderRef ref = lookup.find(id).orElseThrow(() -> new NotFoundException("Work order not found"));
        if (!scope.can("WO_VIEW", ref.factoryId())) throw new NotFoundException("Work order not found");
        return ResponseEntity.status(201).body(service.plan(id, req.baseItemId(), req.hydrationItemId(), req.deviceTime()));
    }
}
