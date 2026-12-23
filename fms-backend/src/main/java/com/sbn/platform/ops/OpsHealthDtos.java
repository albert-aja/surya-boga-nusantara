package com.sbn.platform.ops;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Operational readiness and scheduled job run DTOs. */
record JobRunEntry(
        UUID id,
        String jobName,
        String instanceId,
        Instant startedAt,
        Instant finishedAt,
        String status,
        int itemsProcessed,
        String errorMessage) { }

record OpsHealthSummaryResponse(
        String overallStatus,
        boolean databaseUp,
        String flywayVersion,
        String flywayDescription,
        boolean storageWritable,
        String storagePath,
        List<JobRunEntry> recentJobs,
        Instant checkedAt) { }
