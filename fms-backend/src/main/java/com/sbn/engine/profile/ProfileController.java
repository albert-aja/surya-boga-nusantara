package com.sbn.engine.profile;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/engine/profiles")
class ProfileController {

    private final ProfileAdminService service;

    ProfileController(ProfileAdminService service) {
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PROFILE_MANAGE')")
    ResponseEntity<ProfileResponse> create(@Valid @RequestBody ProfileRequest req) {
        return ResponseEntity.status(201).body(service.create(req));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PROFILE_VIEW')")
    List<ProfileResponse> list(@RequestParam UUID factoryId, @RequestParam(required = false) String ruleCode) {
        return service.list(factoryId, ruleCode);
    }

    /** Every rule a profile can be made for, with its param fields, sorted by code. */
    @GetMapping("/rules")
    @PreAuthorize("hasAuthority('PROFILE_VIEW')")
    List<ProfileRuleEntry> rules() {
        return RuleParamCatalog.ruleCodes().stream().sorted()
                .map(code -> new ProfileRuleEntry(code, RuleParamCatalog.requiresItem(code), RuleParamCatalog.fields(code)))
                .toList();
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('PROFILE_MANAGE')")
    ProfileResponse submit(@PathVariable UUID id) {
        return service.submit(id);
    }

    @PostMapping("/{id}/retire")
    @PreAuthorize("hasAuthority('PROFILE_MANAGE')")
    ProfileResponse retire(@PathVariable UUID id) {
        return service.retire(id);
    }
}
