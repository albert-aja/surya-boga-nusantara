package com.sbn.packing;

import com.sbn.platform.packaging.PackMatchPort;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

record PackagingMatchRequest(@NotNull UUID factoryId, @Size(max = 50) List<@NotNull UUID> packagingLotIds,
                             @Size(max = 50) List<@NotBlank String> packagingLotNos, @NotNull Instant deviceTime) { }

/** What the line should carry, what has been issued to it, and the newest match of this factory. */
record PackagingMatchView(boolean required, List<PackMatchPort.Art> expected, List<PackMatchPort.Roll> issued, Last last) {

    /** {@code loaded} is what that check looked at, as its trace recorded it. */
    record Last(UUID id, Instant createdAt, String flagCodes, boolean blocking, boolean stale, List<Loaded> loaded) { }

    record Loaded(String lotNo, LoadedArt art, boolean issued) { }

    record LoadedArt(String specId, String specVersionId, int versionNo, String brand, String flavorCode, String itemId, String itemCode,
                     String market, String plantCode) { }
}
