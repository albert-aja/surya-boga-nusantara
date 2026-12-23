package com.pms.packaging;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/packaging/plant-profiles")
class PlantProfileController {

    private final PlantProfileService service;

    PlantProfileController(PlantProfileService service) {
        this.service = service;
    }

    @GetMapping @PreAuthorize("hasAuthority('PACKAGING_VIEW')")
    List<PlantProfile> list(@RequestParam(required = false) UUID factoryId) { return service.list(factoryId); }

    @GetMapping("/{id}") @PreAuthorize("hasAuthority('PACKAGING_VIEW')")
    PlantProfile get(@PathVariable UUID id) { return service.get(id); }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAuthority('PACKAGING_MANAGE')")
    PlantProfile create(@Valid @RequestBody PlantProfileRequest req) { return service.create(req); }

    @PutMapping("/{id}") @PreAuthorize("hasAuthority('PACKAGING_MANAGE')")
    PlantProfile update(@PathVariable UUID id, @Valid @RequestBody PlantProfileRequest req) { return service.update(id, req); }

    @PostMapping("/{id}/submit") @PreAuthorize("hasAuthority('PACKAGING_MANAGE')")
    PlantProfile submit(@PathVariable UUID id) { return service.submit(id); }

    @PostMapping("/{id}/approve") @PreAuthorize("hasAuthority('PACKAGING_APPROVE')")
    PlantProfile approve(@PathVariable UUID id, @Valid @RequestBody(required = false) NoteRequest req) {
        return service.approve(id, req == null ? null : req.note());
    }

    @PostMapping("/{id}/reject") @PreAuthorize("hasAuthority('PACKAGING_APPROVE')")
    PlantProfile reject(@PathVariable UUID id, @Valid @RequestBody(required = false) NoteRequest req) {
        return service.reject(id, req == null ? null : req.note());
    }

    @PostMapping("/{id}/retire") @PreAuthorize("hasAuthority('PACKAGING_APPROVE')")
    PlantProfile retire(@PathVariable UUID id, @Valid @RequestBody(required = false) NoteRequest req) {
        return service.retire(id, req == null ? null : req.note());
    }
}
