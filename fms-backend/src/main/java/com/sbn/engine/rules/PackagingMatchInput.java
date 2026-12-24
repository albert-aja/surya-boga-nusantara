package com.sbn.engine.rules;

import java.util.List;

/** The art the packing order pinned, and the art on the rolls that are on the line. */
public record PackagingMatchInput(List<PackArt> expected, List<LoadedArt> loaded) {

    public record PackArt(String specId, String specVersionId, String brand, String flavorCode, String itemId, String market,
                          String plantCode) { }

    /** {@code art} is null when nothing is recorded for the roll. */
    public record LoadedArt(String lotNo, PackArt art, boolean issued) { }
}
