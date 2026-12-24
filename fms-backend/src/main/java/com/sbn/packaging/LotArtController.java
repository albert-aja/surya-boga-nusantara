package com.sbn.packaging;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/packaging/lots")
class LotArtController {

    private final LotArtService service;

    LotArtController(LotArtService service) {
        this.service = service;
    }

    @GetMapping("/{lotId}/art") @PreAuthorize("hasAuthority('PACKAGING_VIEW')")
    LotArtView art(@PathVariable UUID lotId) { return service.view(lotId); }

    @PostMapping("/{lotId}/art") @PreAuthorize("hasAuthority('QA_RELEASE')")
    LotArtView record(@PathVariable UUID lotId, @Valid @RequestBody RecordArtRequest req) { return service.record(lotId, req); }
}
