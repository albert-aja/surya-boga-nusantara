package com.pms.trace;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only lot page API: one lot's header, open flags, holds, stock and the checks that were run on it. */
@RestController
@RequestMapping("/api/v1/lots")
class LotController {

    private final LotDetailService service;

    LotController(LotDetailService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('TRACE_VIEW')")
    LotDtos.LotDetail get(@PathVariable UUID id) {
        return service.detail(id);
    }

    @GetMapping("/{id}/checks")
    @PreAuthorize("hasAuthority('TRACE_VIEW')")
    List<LotChecks.CheckRow> checks(@PathVariable UUID id, @RequestParam(defaultValue = "50") int limit) {
        return service.checks(id, limit);
    }
}
