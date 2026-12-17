package com.pms.compliance;

import java.time.LocalDate;
import java.util.UUID;

/** A Halal certificate held by a supplier, for one item or (itemId null) for everything the supplier sells. */
record HalalCertificate(UUID id, UUID supplierId, UUID itemId, String certNo, String issuer,
                        LocalDate validFrom, LocalDate validTo, String status) { }
