package com.pms.engine;

import com.pms.platform.idempotency.IdempotencyService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/engine")
class EngineController {

    private final EngineRunService service;
    private final IdempotencyService idempotency;

    EngineController(EngineRunService service, IdempotencyService idempotency) {
        this.service = service;
        this.idempotency = idempotency;
    }

    @PostMapping("/run/aql")
    @PreAuthorize("hasAuthority('ENGINE_RUN')")
    ResponseEntity<AqlRunResponse> runAql(@RequestHeader(value = "Idempotency-Key", required = false) UUID key,
                                          @Valid @RequestBody AqlRunRequest req) {
        return idempotency.execute("engine.run.aql", key, req, 200, "calculation_trace",
                AqlRunResponse::traceId, AqlRunResponse.class, () -> service.runAql(req));
    }
}
