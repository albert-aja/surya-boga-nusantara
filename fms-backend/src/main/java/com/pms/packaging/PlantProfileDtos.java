package com.pms.packaging;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

record LocalizedText(@Size(max = 300) String id, @Size(max = 300) String en) { }

/** Used to create a draft and to edit one. A draft may be unfinished; a submit checks it is complete. */
record PlantProfileRequest(@NotNull UUID factoryId, @NotBlank String plantCode, @NotNull @Size(max = 150) String companyName,
                           @NotNull @Size(max = 6) List<@Size(max = 150) String> addressLines, @Size(max = 60) String halalCertId,
                           @NotNull LocalizedText sharedLineAllergens, @NotNull LocalDate effectiveFrom, Boolean sample) { }

record PlantProfile(UUID id, UUID factoryId, String plantCode, int versionNo, String status, boolean sample, String companyName,
                    List<String> addressLines, String halalCertId, LocalizedText sharedLineAllergens, LocalDate effectiveFrom,
                    UUID createdBy, UUID submittedBy, UUID approvedBy, Instant decidedAt, String decisionNote) { }
