package com.pms.architecture;

import org.junit.jupiter.api.Test;

class ComplianceOwnershipTest {

    /** Only the compliance module touches compliance.* tables. */
    @Test
    void onlyTheComplianceModuleMentionsComplianceTables() throws java.io.IOException {
        java.nio.file.Path root = java.nio.file.Path.of("src/main/java/com/pms");
        java.util.regex.Pattern tables = java.util.regex.Pattern.compile("\\bcompliance\\.(halal_certificate|item_compliance|lot_hold|item_release_rule)\\b");
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(root)) {
            java.util.List<String> offenders = files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> !f.toString().replace('\\', '/').contains("/com/pms/compliance/"))
                    .filter(f -> { try { return tables.matcher(java.nio.file.Files.readString(f)).find(); } catch (java.io.IOException e) { throw new RuntimeException(e); } })
                    .map(java.nio.file.Path::toString).toList();
            org.assertj.core.api.Assertions.assertThat(offenders).as("files outside compliance that touch compliance.* tables").isEmpty();
        }
    }
}
