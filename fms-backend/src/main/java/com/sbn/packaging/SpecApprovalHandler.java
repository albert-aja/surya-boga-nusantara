package com.sbn.packaging;

import com.sbn.approval.ApprovalOutcomeHandler;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Turns the outcome of a PACKAGING_SPEC approval into the version status. */
@Component
class SpecApprovalHandler implements ApprovalOutcomeHandler {

    private final SpecService service;

    SpecApprovalHandler(SpecService service) {
        this.service = service;
    }

    @Override
    public boolean supports(String docType) {
        return SpecService.DOC_TYPE.equals(docType);
    }

    @Override
    public void onApproved(UUID docId, UUID decidedBy, String note) {
        service.completeApproval(docId, decidedBy, note);
    }

    @Override
    public void onRejected(UUID docId, UUID decidedBy, String reason) {
        service.completeRejection(docId, decidedBy, reason);
    }

    @Override
    public void onCancelled(UUID docId, UUID actorId) {
        service.completeCancellation(docId, actorId);
    }
}
