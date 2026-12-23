package com.sbn.qc;

import java.util.UUID;

record InspectionRef(UUID id, UUID factoryId, UUID itemId, UUID lotId, UUID subjectId, String status) { }
