package com.pms.compliance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;

record CertRequest(@NotNull UUID supplierId, UUID itemId, @NotBlank String certNo, @NotBlank String issuer,
                   @NotNull LocalDate validFrom, @NotNull LocalDate validTo) { }

record CertResponse(UUID id, UUID supplierId, UUID itemId, String certNo, String issuer,
                    LocalDate validFrom, LocalDate validTo, String status) {
    static CertResponse of(HalalCertificate c) {
        return new CertResponse(c.id(), c.supplierId(), c.itemId(), c.certNo(), c.issuer(), c.validFrom(), c.validTo(), c.status());
    }
}

record ItemFlagRequest(boolean halalRequired) { }

record ItemFlagResponse(UUID itemId, boolean halalRequired) { }
