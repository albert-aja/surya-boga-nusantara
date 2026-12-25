package com.sbn.qc;

import com.sbn.approval.ApprovalOutcomeHandler;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class NcrApprovalHandler implements ApprovalOutcomeHandler {

    private final NcrService service;

    NcrApprovalHandler(NcrService service) {
        this.service = service;
    }

    @Override
    public boolean supports(String docType) {
        return "NCR".equals(docType);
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
