package com.sbn.packaging;

import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.node.ObjectNode;

@RestController
@RequestMapping("/api/v1/packaging/specs")
class ProofController {

    private final ProofService service;

    ProofController(ProofService service) {
        this.service = service;
    }

    /** The payload the web preview draws. Without a lot, {@code factoryId} says which plant; with one, the plant is worked out from the lot. */
    @GetMapping("/{id}/versions/{no}/proof") @PreAuthorize("hasAuthority('PACKAGING_VIEW')")
    ObjectNode proof(@PathVariable UUID id, @PathVariable int no, @RequestParam(required = false) UUID factoryId,
                     @RequestParam(required = false) UUID lotId, @RequestParam(required = false) String plantCode) {
        return service.proof(id, no, factoryId, lotId, plantCode);
    }
}
