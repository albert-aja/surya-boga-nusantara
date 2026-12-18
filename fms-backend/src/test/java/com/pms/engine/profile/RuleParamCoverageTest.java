package com.pms.engine.profile;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Every profile param a rule reads must be in the catalog, or forms drawn from it would drop that param on edit. */
class RuleParamCoverageTest {

    private static final Pattern CODE = Pattern.compile("code\\(\\)\\s*\\{\\s*return\\s+\"([A-Z0-9_]+)\"");
    private static final Pattern READ = Pattern.compile(
            "(?:RuleParams\\.\\w+\\(params,\\s*|params\\.(?:get|containsKey|getOrDefault)\\()\"(\\w+)\"");

    @Test
    void everyParamARuleReadsIsInItsCatalogEntry() throws IOException {
        List<String> missing = new ArrayList<>();
        int rules = 0;
        try (Stream<Path> files = Files.list(Path.of("src/main/java/com/pms/engine/rules"))) {
            for (Path f : files.filter(p -> p.toString().endsWith("Rule.java")).toList()) {
                String src = Files.readString(f);
                Matcher code = CODE.matcher(src);
                if (!code.find()) continue;
                rules++;
                Set<String> catalog = RuleParamCatalog.fields(code.group(1)).stream().map(RuleParamCatalog.ParamField::key)
                        .collect(Collectors.toSet());
                Matcher read = READ.matcher(src);
                while (read.find()) {
                    if (!catalog.contains(read.group(1))) missing.add(code.group(1) + "." + read.group(1));
                }
            }
        }
        assertThat(rules).as("rules scanned").isGreaterThanOrEqualTo(18);
        assertThat(missing).as("params read by rules but absent from RuleParamCatalog").isEmpty();
    }
}
