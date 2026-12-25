package com.sbn.cost;

import com.sbn.approval.ApprovalOutcomeHandler;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class OverheadRuleApprovalHandler implements ApprovalOutcomeHandler {

    private final OverheadService service;

    OverheadRuleApprovalHandler(OverheadService service) {
        this.service = service;
    }

    @Override
    public boolean supports(String docType) {
        return "OVERHEAD_RULE".equals(docType);
    }

    @Override
    public void onApproved(UUID docId, UUID decidedBy, String note) {
        service.completeApproval(docId, decidedBy);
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
