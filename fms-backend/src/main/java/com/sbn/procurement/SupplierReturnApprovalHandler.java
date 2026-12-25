package com.sbn.procurement;

import com.sbn.approval.ApprovalOutcomeHandler;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class SupplierReturnApprovalHandler implements ApprovalOutcomeHandler {

    private final SupplierReturnService service;

    SupplierReturnApprovalHandler(SupplierReturnService service) {
        this.service = service;
    }

    @Override
    public boolean supports(String docType) {
        return "SUPPLIER_RETURN".equals(docType);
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
