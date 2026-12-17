package com.pms.qc;

import com.pms.engine.rules.AqlInput;
import com.pms.engine.rules.WaterActivityInput;
import com.pms.platform.scope.ScopeGuard;
import com.pms.platform.web.NotFoundException;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/qc/inspections/{id}/checks")
class IntakeCheckController {

    private final IntakeCheckService service;
    private final InspectionLookup lookup;
    private final ScopeGuard scope;

    IntakeCheckController(IntakeCheckService service, InspectionLookup lookup, ScopeGuard scope) {
        this.service = service;
        this.lookup = lookup;
        this.scope = scope;
    }

    @PostMapping("/aql")
    @PreAuthorize("hasAuthority('QC_INSPECT')")
    ResponseEntity<CheckResponse> aql(@PathVariable UUID id, @Valid @RequestBody AqlCheckRequest req) {
        requireScope(id, "QC_INSPECT");
        return ResponseEntity.status(201).body(CheckResponse.of(
                service.runAql(id, new AqlInput(req.sampleSize(), req.defectiveUnits()), req.deviceTime())));
    }

    @PostMapping("/water-activity")
    @PreAuthorize("hasAuthority('QC_INSPECT')")
    ResponseEntity<CheckResponse> waterActivity(@PathVariable UUID id, @Valid @RequestBody WaterActivityCheckRequest req) {
        requireScope(id, "QC_INSPECT");
        return ResponseEntity.status(201).body(CheckResponse.of(
                service.runWaterActivity(id, new WaterActivityInput(req.aw(), req.moisturePct()), req.deviceTime())));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('QC_VIEW')")
    List<CheckResponse> list(@PathVariable UUID id) {
        requireScope(id, "QC_VIEW");
        return service.list(id).stream().map(CheckResponse::of).toList();
    }

    private void requireScope(UUID inspectionId, String permission) {
        InspectionRef ref = lookup.find(inspectionId).orElseThrow(() -> new NotFoundException("Inspection not found"));
        if (!scope.can(permission, ref.factoryId())) throw new NotFoundException("Inspection not found");
    }
}
