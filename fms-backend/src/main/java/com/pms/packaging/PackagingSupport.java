package com.pms.packaging;

import com.pms.platform.audit.AuditablePrincipal;
import com.pms.platform.web.ConflictException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.UUID;

/** Small helpers shared by the spec and plant profile services. */
final class PackagingSupport {

    private PackagingSupport() { }

    static UUID currentStaff() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuditablePrincipal p) return p.auditId();
        throw new AccessDeniedException("Not authenticated");
    }

    static void requireStatus(String actual, String expected, String message) {
        if (!actual.equals(expected)) throw new ConflictException(message + " (current status: " + actual + ")");
    }

    static void requireCreator(UUID createdBy) {
        if (!currentStaff().equals(createdBy)) throw new AccessDeniedException("Only the person who created this version can do this");
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
