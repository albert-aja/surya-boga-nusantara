package com.sbn.packaging;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/v1/packaging/specs")
class SpecController {

    private final SpecService service;

    SpecController(SpecService service) {
        this.service = service;
    }

    @GetMapping @PreAuthorize("hasAuthority('PACKAGING_VIEW')")
    List<SpecSummary> list(@RequestParam(required = false) UUID itemId, @RequestParam(required = false) String brand,
                           @RequestParam(required = false) String flavorCode, @RequestParam(required = false) String market) {
        return service.list(itemId, brand, flavorCode, market);
    }

    @GetMapping("/{id}") @PreAuthorize("hasAuthority('PACKAGING_VIEW')")
    SpecDetail get(@PathVariable UUID id) { return service.get(id); }

    @GetMapping("/{id}/versions/{no}") @PreAuthorize("hasAuthority('PACKAGING_VIEW')")
    VersionDetail version(@PathVariable UUID id, @PathVariable int no) { return service.version(id, no); }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAuthority('PACKAGING_MANAGE')")
    SpecDetail create(@Valid @RequestBody CreateSpecRequest req) { return service.create(req); }

    @PostMapping("/{id}/versions") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAuthority('PACKAGING_MANAGE')")
    VersionDetail newVersion(@PathVariable UUID id, @Valid @RequestBody VersionRequest req) { return service.newVersion(id, req); }

    @PutMapping("/{id}/versions/{no}") @PreAuthorize("hasAuthority('PACKAGING_MANAGE')")
    VersionDetail update(@PathVariable UUID id, @PathVariable int no, @Valid @RequestBody VersionRequest req) { return service.update(id, no, req); }

    @DeleteMapping("/{id}/versions/{no}") @ResponseStatus(HttpStatus.NO_CONTENT) @PreAuthorize("hasAuthority('PACKAGING_MANAGE')")
    void discard(@PathVariable UUID id, @PathVariable int no) { service.discard(id, no); }

    @PostMapping("/{id}/versions/{no}/submit") @PreAuthorize("hasAuthority('PACKAGING_MANAGE')")
    VersionDetail submit(@PathVariable UUID id, @PathVariable int no) { return service.submit(id, no); }

    @PostMapping("/{id}/versions/{no}/approve") @PreAuthorize("hasAuthority('PACKAGING_APPROVE')")
    VersionDetail approve(@PathVariable UUID id, @PathVariable int no, @Valid @RequestBody(required = false) NoteRequest req) {
        return service.approve(id, no, req == null ? null : req.note());
    }

    @PostMapping("/{id}/versions/{no}/reject") @PreAuthorize("hasAuthority('PACKAGING_APPROVE')")
    VersionDetail reject(@PathVariable UUID id, @PathVariable int no, @Valid @RequestBody(required = false) NoteRequest req) {
        return service.reject(id, no, req == null ? null : req.note());
    }

    @PostMapping("/{id}/versions/{no}/retire") @PreAuthorize("hasAuthority('PACKAGING_APPROVE')")
    VersionDetail retire(@PathVariable UUID id, @PathVariable int no, @Valid @RequestBody(required = false) NoteRequest req) {
        return service.retire(id, no, req == null ? null : req.note());
    }

    @PutMapping("/{id}/packaging-item") @PreAuthorize("hasAuthority('PACKAGING_MANAGE')")
    SpecDetail setPackagingItem(@PathVariable UUID id, @RequestBody PackagingItemRequest req) {
        return service.setPackagingItem(id, req.packagingItemId());
    }
}
