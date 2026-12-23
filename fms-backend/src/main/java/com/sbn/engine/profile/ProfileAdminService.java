package com.sbn.engine.profile;

import com.sbn.approval.ApprovalService;
import com.sbn.approval.ApprovalSubmitCommand;
import com.sbn.platform.audit.AuditService;
import com.sbn.platform.audit.AuditablePrincipal;
import com.sbn.platform.scope.ScopeGuard;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.NotFoundException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Authorized profile administration. Activation happens only through the approval engine. */
@Service
class ProfileAdminService {

    private static final String MANAGE = "PROFILE_MANAGE";
    private static final String VIEW = "PROFILE_VIEW";

    private final ProcessProfileService profiles;
    private final ApprovalService approvals;
    private final ScopeGuard scope;
    private final AuditService audit;

    ProfileAdminService(ProcessProfileService profiles, ApprovalService approvals, ScopeGuard scope, AuditService audit) {
        this.profiles = profiles;
        this.approvals = approvals;
        this.scope = scope;
        this.audit = audit;
    }

    @Transactional
    ProfileResponse create(ProfileRequest req) {
        requireManage();
        String ruleCode = req.ruleCode().trim().toUpperCase();
        if (ProfileParamValidator.requiresItem(ruleCode) && req.itemId() == null) {
            throw new BusinessRuleException("PROFILE_ITEM_REQUIRED", ruleCode + " profiles must be item-specific (set itemId)");
        }
        try {
            ProfileParamValidator.validate(ruleCode, req.params());
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("PROFILE_PARAMS_INVALID", e.getMessage());
        }
        ProcessProfile p = profiles.create(req.factoryId(), ruleCode, req.itemId(), req.effectiveFrom(), req.params());
        ProfileResponse res = ProfileResponse.of(p);
        audit.record("PROCESS_PROFILE_CREATED", "process_profile", p.getId(), p.getFactoryId(), null, res);
        return res;
    }

    @Transactional(readOnly = true)
    List<ProfileResponse> list(UUID factoryId, String ruleCode) {
        if (!scope.can(VIEW, factoryId)) throw new NotFoundException("Factory not found");
        return profiles.list(factoryId, ruleCode).stream().map(ProfileResponse::of).toList();
    }

    @Transactional
    ProfileResponse submit(UUID id) {
        requireManage();
        ProcessProfile p = load(id);
        if (p.getStatus() != ProfileStatus.DRAFT) {
            throw new BusinessRuleException("PROFILE_NOT_DRAFT", "Only a DRAFT profile can be submitted");
        }
        approvals.submit(new ApprovalSubmitCommand("PROCESS_PROFILE", p.getId(),
                p.getRuleCode() + " v" + p.getVersion(), p.getFactoryId(), null, currentStaff(),
                Map.of("rule_code", p.getRuleCode()), null));
        audit.record("PROCESS_PROFILE_SUBMITTED", "process_profile", p.getId(), p.getFactoryId(), null, ProfileResponse.of(p));
        return ProfileResponse.of(p);
    }

    @Transactional
    ProfileResponse retire(UUID id) {
        requireManage();
        ProcessProfile p = load(id);
        try {
            profiles.retire(id);
        } catch (IllegalStateException e) {
            throw new BusinessRuleException("PROFILE_NOT_ACTIVE", e.getMessage());
        }
        ProfileResponse res = ProfileResponse.of(load(id));
        audit.record("PROCESS_PROFILE_RETIRED", "process_profile", p.getId(), p.getFactoryId(), null, res);
        return res;
    }

    private ProcessProfile load(UUID id) {
        try {
            return profiles.find(id);
        } catch (IllegalArgumentException e) {
            throw new NotFoundException("Profile not found");
        }
    }

    private void requireManage() {
        if (!scope.current().isOrgWide(MANAGE)) throw new AccessDeniedException("Org-wide " + MANAGE + " is required");
    }

    private static UUID currentStaff() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuditablePrincipal p) return p.auditId();
        throw new AccessDeniedException("Not authenticated");
    }
}
