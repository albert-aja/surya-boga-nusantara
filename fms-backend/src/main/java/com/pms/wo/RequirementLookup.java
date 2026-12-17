package com.pms.wo;

import java.util.List;
import java.util.UUID;

interface RequirementLookup {
    List<Requirement> forWorkOrder(UUID woId);
}
