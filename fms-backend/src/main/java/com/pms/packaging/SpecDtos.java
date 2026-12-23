package com.pms.packaging;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

record CreateSpecRequest(@NotNull UUID itemId, @NotBlank String market, UUID packagingItemId, @NotNull LocalDate effectiveFrom,
                         Boolean sample, @NotNull JsonNode content) { }

record VersionRequest(@NotNull LocalDate effectiveFrom, Boolean sample, @NotNull JsonNode content) { }

record NoteRequest(@Size(max = 500) String note) { }

/** brand, flavorCode and sizeCode come from the content of the latest version. */
record SpecSummary(UUID id, UUID itemId, String itemCode, String itemName, String market, String brand, String flavorCode,
                   String sizeCode, UUID packagingItemId, Integer currentVersionNo, String currentStatus, int latestVersionNo,
                   String latestStatus, boolean sample) { }

record VersionSummary(int versionNo, String status, boolean sample, LocalDate effectiveFrom, UUID createdBy, UUID submittedBy,
                      UUID approvedBy, Instant decidedAt, String decisionNote) { }

record VersionDetail(UUID id, UUID specId, int versionNo, String status, boolean sample, LocalDate effectiveFrom, UUID createdBy,
                     UUID submittedBy, UUID approvedBy, Instant decidedAt, String decisionNote, JsonNode content) { }

record SpecDetail(SpecSummary summary, List<VersionSummary> versions) { }
