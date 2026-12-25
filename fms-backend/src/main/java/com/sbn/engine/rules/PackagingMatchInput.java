package com.sbn.engine.rules;

import java.util.List;

/** The art the packing order pinned, and the art on the rolls that are on the line. */
public record PackagingMatchInput(List<PackArt> expected, List<LoadedArt> loaded) {

    /** {@code versionNo} and {@code itemCode} only name the version and item for whoever reads the trace. */
    public record PackArt(String specId, String specVersionId, int versionNo, String brand, String flavorCode, String itemId,
                          String itemCode, String market, String plantCode) { }

    /** {@code art} is null when nothing is recorded for the roll. */
    public record LoadedArt(String lotNo, PackArt art, boolean issued) { }
}
