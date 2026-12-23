package com.sbn.platform.identity;

import com.sbn.platform.audit.AuditablePrincipal;
import com.sbn.platform.scope.ScopeContext;
import java.util.Set;
import java.util.UUID;

public record PmsPrincipal(UUID staffProfileId, String issuer, String subject,
                           Set<String> permissions, ScopeContext scope) implements AuditablePrincipal {
    @Override
    public UUID auditId() {
        return staffProfileId;
    }
}
