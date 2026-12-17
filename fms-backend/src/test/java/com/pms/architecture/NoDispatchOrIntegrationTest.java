package com.pms.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Food factory scope: no dispatch/shipment and no SMS integration module in running code. */
class NoDispatchOrIntegrationTest {

    private static final Path ROOT = Path.of("src/main/java/com/pms");

    @Test
    void noClassNamedShipment() throws IOException {
        try (Stream<Path> files = Files.walk(ROOT)) {
            List<String> offenders = files.filter(f -> f.getFileName().toString().startsWith("Shipment"))
                    .map(Path::toString).toList();
            assertThat(offenders).as("Shipment* classes").isEmpty();
        }
    }

    @Test
    void noCodeReferencesTheIntegrationPackage() throws IOException {
        try (Stream<Path> files = Files.walk(ROOT)) {
            List<String> offenders = files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> {
                        try { return Files.readString(f).contains("com.pms.platform.integration"); }
                        catch (IOException e) { throw new RuntimeException(e); }
                    })
                    .map(Path::toString).toList();
            assertThat(offenders).as("files referencing com.pms.platform.integration").isEmpty();
        }
    }

    @Test
    void integrationPackageDirectoryIsGone() {
        assertThat(Files.exists(ROOT.resolve("platform/integration"))).isFalse();
    }
}
