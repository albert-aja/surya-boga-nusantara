package com.sbn.architecture;

import org.junit.jupiter.api.Test;

class ColdChainOwnershipTest {

    /** Only the coldchain module touches cold.* tables. */
    @Test
    void onlyTheColdChainModuleMentionsColdTables() throws java.io.IOException {
        java.nio.file.Path root = java.nio.file.Path.of("src/main/java/com/sbn");
        java.util.regex.Pattern tables = java.util.regex.Pattern.compile("\\bcold\\.(zone_reading)\\b");
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(root)) {
            java.util.List<String> offenders = files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> !f.toString().replace('\\', '/').contains("/com/sbn/coldchain/"))
                    .filter(f -> { try { return tables.matcher(java.nio.file.Files.readString(f)).find(); } catch (java.io.IOException e) { throw new RuntimeException(e); } })
                    .map(java.nio.file.Path::toString).toList();
            org.assertj.core.api.Assertions.assertThat(offenders).as("files outside coldchain that touch cold.* tables").isEmpty();
        }
    }
}
