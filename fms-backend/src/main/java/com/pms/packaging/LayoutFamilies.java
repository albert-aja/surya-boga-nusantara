package com.pms.packaging;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The layout families the web renderer knows, with the brand each belongs to and whether the pack is sold by volume. */
final class LayoutFamilies {

    record Family(String code, String brand, boolean volume) { }

    private static final Map<String, Family> FAMILIES = new LinkedHashMap<>();

    static {
        add(new Family("POP_ART_POUCH_V1", "VELO", false));
        add(new Family("BATIK_WHITE_GROUND_V1", "LOKA", false));
        add(new Family("WRAP_LABEL_PET_V1", "TEYA", true));
    }

    private LayoutFamilies() { }

    private static void add(Family f) {
        FAMILIES.put(f.code(), f);
    }

    static Optional<Family> find(String code) {
        return code == null ? Optional.empty() : Optional.ofNullable(FAMILIES.get(code));
    }

    /** The family codes, in a stable order. */
    static Set<String> codes() {
        return java.util.Collections.unmodifiableSet(FAMILIES.keySet());
    }
}
