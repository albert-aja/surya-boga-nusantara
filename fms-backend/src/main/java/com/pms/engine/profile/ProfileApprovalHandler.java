package com.pms.engine.profile;

import com.pms.approval.ApprovalOutcomeHandler;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Turns an approved PROCESS_PROFILE request into an ACTIVE profile. Rejection leaves the draft as it is. */
@Component
class ProfileApprovalHandler implements ApprovalOutcomeHandler {

    private final ProcessProfileService service;

    ProfileApprovalHandler(ProcessProfileService service) {
        this.service = service;
    }

    @Override
    public boolean supports(String docType) {
        return "PROCESS_PROFILE".equals(docType);
    }

    @Override
    public void onApproved(UUID docId, UUID decidedBy, String note) {
        service.completeActivation(docId);
    }

    @Override
    public void onRejected(UUID docId, UUID decidedBy, String reason) {
        // stays DRAFT; the author can edit by creating a new version
    }
}
