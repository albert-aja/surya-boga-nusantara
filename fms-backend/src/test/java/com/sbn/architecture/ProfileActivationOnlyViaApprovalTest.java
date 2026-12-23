package com.sbn.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Profiles go live only through the approval engine: no production code outside the profile package activates one. */
class ProfileActivationOnlyViaApprovalTest {

    @Test
    void onlyTheProfilePackageCallsActivate() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java/com/sbn"))) {
            List<String> offenders = files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> !f.toString().replace('\\', '/').contains("/com/sbn/engine/profile/"))
                    .filter(f -> {
                        try {
                            String s = Files.readString(f);
                            return s.contains("ProcessProfileService") && s.matches("(?s).*\\.activate\\(.*");
                        } catch (IOException e) { throw new RuntimeException(e); }
                    }).map(Path::toString).toList();
            assertThat(offenders).isEmpty();
        }
    }
}
