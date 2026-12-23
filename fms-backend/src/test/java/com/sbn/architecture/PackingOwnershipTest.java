package com.sbn.architecture;

import org.junit.jupiter.api.Test;

class PackingOwnershipTest {

    /** Only the packing module touches pack.* tables. */
    @Test
    void onlyThePackingModuleMentionsPackTables() throws java.io.IOException {
        java.nio.file.Path root = java.nio.file.Path.of("src/main/java/com/sbn");
        java.util.regex.Pattern tables = java.util.regex.Pattern.compile("\\bpack\\.(pack_check)\\b");
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(root)) {
            java.util.List<String> offenders = files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> !f.toString().replace('\\', '/').contains("/com/sbn/packing/"))
                    .filter(f -> { try { return tables.matcher(java.nio.file.Files.readString(f)).find(); } catch (java.io.IOException e) { throw new RuntimeException(e); } })
                    .map(java.nio.file.Path::toString).toList();
            org.assertj.core.api.Assertions.assertThat(offenders).as("files outside packing that touch pack.* tables").isEmpty();
        }
    }
}
