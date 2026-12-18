package com.pms.process;

import com.pms.platform.idempotency.IdempotencyService;
import com.pms.platform.scope.ScopeGuard;
import com.pms.platform.web.NotFoundException;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/process")
class ProcessController {

    private final ProcessCheckService service;
    private final ScopeGuard scope;
    private final IdempotencyService idempotency;

    ProcessController(ProcessCheckService service, ScopeGuard scope, IdempotencyService idempotency) {
        this.service = service;
        this.scope = scope;
        this.idempotency = idempotency;
    }

    @PostMapping("/rule-checks")
    @PreAuthorize("hasAuthority('PROCESS_CHECK')")
    ResponseEntity<RuleCheckResponse> check(@RequestHeader("Idempotency-Key") UUID key, @Valid @RequestBody RuleCheckRequest req) {
        requireScope("PROCESS_CHECK", req.factoryId());
        return idempotency.execute("process.rule-check", key, req, 201, "calculation_trace", RuleCheckResponse::traceId,
                RuleCheckResponse.class, () -> {
            ProcessCheckService.CheckResult r = service.run(req.factoryId(), req.ruleCode(), req.itemId(), req.subjectType(), req.subjectId(),
                    req.deviceTime(), req.input());
            return new RuleCheckResponse(r.traceId(), r.metrics(),
                    r.flags().stream().map(f -> new FlagResponse(f.code(), f.severity())).toList(), r.blocking());
        });
    }

    @GetMapping("/rule-checks")
    @PreAuthorize("hasAuthority('PROCESS_VIEW')")
    List<TraceResponse> list(@RequestParam UUID factoryId, @RequestParam String subjectType, @RequestParam UUID subjectId,
                             @RequestParam(defaultValue = "20") int limit) {
        requireScope("PROCESS_VIEW", factoryId);
        return service.list(factoryId, subjectType, subjectId, limit);
    }

    @GetMapping("/rules")
    @PreAuthorize("hasAuthority('PROCESS_VIEW')")
    List<String> rules() {
        return service.codes().stream().sorted().toList();
    }

    private void requireScope(String permission, UUID factoryId) {
        if (!scope.can(permission, factoryId)) throw new NotFoundException("Factory not found");
    }
}
