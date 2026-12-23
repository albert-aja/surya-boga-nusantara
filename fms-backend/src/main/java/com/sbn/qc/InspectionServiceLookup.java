package com.sbn.qc;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Adapter: reads the inspection header through {@link InspectionService}. Deliberately not transactional itself: loadHeader's own
 * transaction would otherwise be marked rollback-only by the NotFoundException this adapter turns into an empty result.
 */
@Component
class InspectionServiceLookup implements InspectionLookup {

    private final InspectionService inspections;

    InspectionServiceLookup(InspectionService inspections) {
        this.inspections = inspections;
    }

    @Override
    public Optional<InspectionRef> find(UUID inspectionId) {
        try {
            InspectionService.InspectionHeader h = inspections.loadHeader(inspectionId);
            return Optional.of(new InspectionRef(h.id(), h.factoryId(), h.itemId(), h.lotId(), h.subjectId(), h.status()));
        } catch (com.sbn.platform.web.NotFoundException e) {
            return Optional.empty();
        }
    }
}
