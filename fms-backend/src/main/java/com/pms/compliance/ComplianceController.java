package com.pms.compliance;

import com.pms.platform.audit.AuditService;
import com.pms.platform.scope.ScopeGuard;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/compliance")
class ComplianceController {

    private static final String MANAGE = "HALAL_MANAGE";

    private final HalalCertificateService service;
    private final ScopeGuard scope;
    private final AuditService audit;

    ComplianceController(HalalCertificateService service, ScopeGuard scope, AuditService audit) {
        this.service = service;
        this.scope = scope;
        this.audit = audit;
    }

    @GetMapping("/halal-certificates")
    @PreAuthorize("hasAuthority('HALAL_VIEW')")
    List<CertResponse> list(@RequestParam(required = false) UUID supplierId) {
        return service.list(supplierId).stream().map(CertResponse::of).toList();
    }

    @PostMapping("/halal-certificates")
    @PreAuthorize("hasAuthority('HALAL_MANAGE')")
    ResponseEntity<CertResponse> create(@Valid @RequestBody CertRequest req) {
        requireOrgWide();
        CertResponse res = CertResponse.of(service.create(req));
        audit.record("HALAL_CERT_CREATED", "halal_certificate", res.id(), null, null, res);
        return ResponseEntity.status(201).body(res);
    }

    @PostMapping("/halal-certificates/{id}/revoke")
    @PreAuthorize("hasAuthority('HALAL_MANAGE')")
    CertResponse revoke(@PathVariable UUID id) {
        requireOrgWide();
        CertResponse res = CertResponse.of(service.revoke(id));
        audit.record("HALAL_CERT_REVOKED", "halal_certificate", id, null, null, res);
        return res;
    }

    @GetMapping("/items/{itemId}")
    @PreAuthorize("hasAuthority('HALAL_VIEW')")
    ItemFlagResponse getItem(@PathVariable UUID itemId) {
        return new ItemFlagResponse(itemId, service.isHalalRequired(itemId));
    }

    @PutMapping("/items/{itemId}")
    @PreAuthorize("hasAuthority('HALAL_MANAGE')")
    ItemFlagResponse setItem(@PathVariable UUID itemId, @RequestBody ItemFlagRequest req) {
        requireOrgWide();
        service.setHalalRequired(itemId, req.halalRequired());
        ItemFlagResponse res = new ItemFlagResponse(itemId, req.halalRequired());
        audit.record("ITEM_HALAL_FLAG_SET", "item_compliance", itemId, null, null, res);
        return res;
    }

    private void requireOrgWide() {
        if (!scope.current().isOrgWide(MANAGE)) throw new AccessDeniedException("Org-wide " + MANAGE + " is required");
    }
}
