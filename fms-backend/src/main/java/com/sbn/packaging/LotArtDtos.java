package com.sbn.packaging;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

record LotArt(UUID specId, int versionNo, String market, String plantCode, String source, UUID woId, Instant recordedAt, boolean sample) { }

/** A spec version whose art may be on a supplier-printed lot: any version that was once approved. */
record ArtChoice(UUID specVersionId, UUID specId, String market, int versionNo, String status) { }

/** {@code applicable} is true only for printed packaging. */
record LotArtView(boolean applicable, LotArt art, List<ArtChoice> choices) { }

record RecordArtRequest(@NotNull UUID specVersionId, @NotNull UUID printedForFactoryId) { }
