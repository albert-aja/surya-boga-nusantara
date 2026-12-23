package com.sbn.inventory;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

interface AdjustmentRepository extends JpaRepository<Adjustment, UUID>, JpaSpecificationExecutor<Adjustment> {
}
