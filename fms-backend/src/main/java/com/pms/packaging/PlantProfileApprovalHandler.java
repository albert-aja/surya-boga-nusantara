package com.pms.packaging;

import com.pms.approval.ApprovalOutcomeHandler;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Turns the outcome of a PLANT_PRINT_PROFILE approval into the profile status. */
@Component
class PlantProfileApprovalHandler implements ApprovalOutcomeHandler {

    private final PlantProfileService service;

    PlantProfileApprovalHandler(PlantProfileService service) {
        this.service = service;
    }

    @Override
    public boolean supports(String docType) {
        return PlantProfileService.DOC_TYPE.equals(docType);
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
