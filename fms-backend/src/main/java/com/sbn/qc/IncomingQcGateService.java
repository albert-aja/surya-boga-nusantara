package com.sbn.qc;

import com.sbn.platform.qc.IncomingQcGate;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Quality-side implementation of {@link IncomingQcGate} invoked when posting goods receipts. */
@Service
class IncomingQcGateService implements IncomingQcGate {

    private final InspectionPlanService plans;
    private final InspectionService inspections;

    IncomingQcGateService(InspectionPlanService plans, InspectionService inspections) {
        this.plans = plans;
        this.inspections = inspections;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean requiresIncomingQc(UUID itemId, UUID categoryId) {
        return plans.resolveActivePlan("INCOMING", itemId, categoryId).isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasOpenIncomingInspection(UUID lotId) {
        return inspections.hasOpenInspectionForLot(lotId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasFailedIncomingInspection(UUID lotId) {
        return inspections.hasFailedInspectionForLot(lotId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID openIncomingInspection(UUID factoryId, UUID receiptLineId, UUID itemId, UUID lotId,
                                       String lotNo, BigDecimal qty, String uom) {
        return inspections.createSystemIncomingInspection(factoryId, receiptLineId, itemId, lotId, lotNo, qty, uom);
    }
}
