package com.sbn.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Engine rules and core types are pure: no Spring, JPA/JDBC or other module imports. */
class EngineBoundaryTest {

    private static final Pattern FORBIDDEN = Pattern.compile(
            "import\\s+(org\\.springframework|jakarta\\.persistence|java\\.sql|javax\\.sql|com\\.pms\\.(inventory|wo|cost|qc|procurement|item|bom|routing|approval|iam|org|platform))\\b");

    @Test
    void pureEnginePackagesHaveNoFrameworkOrModuleImports() throws IOException {
        List<String> offenders = new java.util.ArrayList<>();
        for (String pkg : List.of("core", "rules")) {
            Path dir = Path.of("src/main/java/com/sbn/engine/" + pkg);
            if (!Files.exists(dir)) continue;
            try (Stream<Path> files = Files.walk(dir)) {
                for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                    if (FORBIDDEN.matcher(Files.readString(f)).find()) offenders.add(f.toString());
                }
            }
        }
        assertThat(offenders).as("engine core/rules files with forbidden imports").isEmpty();
    }
}
