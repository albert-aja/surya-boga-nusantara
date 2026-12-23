package com.pms.packaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.pms.packaging.ProofAssembler.ComplianceFacts;
import com.pms.packaging.ProofAssembler.Inputs;
import com.pms.packaging.ProofAssembler.ItemFacts;
import com.pms.packaging.ProofAssembler.Live;
import com.pms.packaging.ProofAssembler.PlantFacts;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class ProofAssemblerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Path EXAMPLE = Path.of("../docs/domain/flatprint-proof.example.json");

    private static Inputs inputs(String status, boolean sample, String market, String content) {
        JsonNode shared = JSON.readTree("{\"id\":\"susu, kedelai\",\"en\":\"milk, soy\"}");
        return new Inputs(status, sample, market, JSON.readTree(content), new ItemFacts("8990000000013"),
                new ComplianceFacts(true, "BPOM RI MD 000000000000"),
                new PlantFacts("TNG", "PT Surya Boga Nusantara", List.of("Sample Industrial Estate", "Tangerang 15710, Indonesia"), "SAMPLE-HALAL-TNG", shared),
                new Live("TNG 21DEC26 SAMPLE", "21 JUN 2027"), Instant.parse("2026-12-23T10:00:00Z"),
                UUID.fromString("00000000-0000-0000-0000-000000000001"), 1, UUID.fromString("00000000-0000-0000-0000-000000000002"));
    }

    private static ObjectNode domestic() {
        return ProofAssembler.assemble(inputs("ACTIVE", true, "DOMESTIC_ID", PackagingFixtures.LOKA_CONTENT));
    }

    @Test
    void assembleOrdersKeysLikeTheWebType() {
        List<String> keys = new ArrayList<>();
        domestic().propertyNames().forEach(keys::add);
        assertThat(keys).containsExactly("spec_status", "sample", "brand", "layout_family", "flavor_code", "market", "gtin", "1_plant",
                "2_flavor_recipe", "3_pack_size", "4_market_region", "5_live_overprint", "proof_meta");
    }

    @Test
    void domesticCarriesComplianceValues() {
        JsonNode reg = domestic().path("4_market_region").path("regulatory");
        assertThat(reg.path("bpom_md").asString()).isEqualTo("BPOM RI MD 000000000000");
        assertThat(reg.path("show_halal_front").asBoolean()).isTrue();
        assertThat(reg.path("sni_standard_back").asString()).isEqualTo("SNI 01-4305-1996");
        assertThat(reg.path("bpom_qr_payload").asString()).isEqualTo("https://example.test/bpom");
        assertThat(domestic().path("gtin").asString()).isEqualTo("8990000000013");
        assertThat(domestic().path("1_plant").path("plant_code").asString()).isEqualTo("TNG");
        assertThat(domestic().path("5_live_overprint").path("kode_produksi").asString()).isEqualTo("TNG 21DEC26 SAMPLE");
    }

    @Test
    void exportNullsDomesticValuesEvenWhenContentHasThem() {
        // PackagingFixtures.LOKA_CONTENT still holds sni_standard_back and bpom_qr_payload.
        JsonNode reg = ProofAssembler.assemble(inputs("ACTIVE", true, "EXPORT_SG", PackagingFixtures.LOKA_CONTENT)).path("4_market_region").path("regulatory");
        assertThat(reg.path("bpom_md").isNull()).isTrue();
        assertThat(reg.path("sni_standard_back").isNull()).isTrue();
        assertThat(reg.path("bpom_qr_payload").isNull()).isTrue();
        assertThat(reg.path("show_halal_front").asBoolean()).isTrue();
    }

    @Test
    void onlyAnActiveVersionIsLabelledActive() {
        for (String status : List.of("DRAFT", "IN_REVIEW", "SUPERSEDED", "RETIRED")) {
            assertThat(ProofAssembler.assemble(inputs(status, false, "DOMESTIC_ID", PackagingFixtures.LOKA_CONTENT)).path("spec_status").asString())
                    .as(status).isEqualTo("DRAFT");
        }
        assertThat(domestic().path("spec_status").asString()).isEqualTo("ACTIVE");
        assertThat(domestic().path("sample").asBoolean()).isTrue();
        assertThat(ProofAssembler.assemble(inputs("ACTIVE", false, "DOMESTIC_ID", PackagingFixtures.LOKA_CONTENT)).path("sample").asBoolean()).isFalse();
    }

    @Test
    void anUnfinishedDraftStillAssemblesWithEmptyDefaults() {
        String sparse = """
                {"brand":"LOKA","layout_family":"BATIK_WHITE_GROUND_V1","flavor_code":"ORIGINAL","2_flavor_recipe":{},
                 "3_pack_size":{"size_code":"30g","net_weight_display":"30 g","servings_per_pack":1},"4_market_region":{"languages":["id"]}}""";
        ObjectNode p = ProofAssembler.assemble(inputs("DRAFT", true, "DOMESTIC_ID", sparse));
        assertThat(p.path("4_market_region").path("handling_icons").isArray()).isTrue();
        assertThat(p.path("4_market_region").path("handling_icons")).isEmpty();
        assertThat(p.path("4_market_region").path("consumer_care").isObject()).isTrue();
        assertThat(p.path("2_flavor_recipe").path("nutrition").path("rows").isArray()).isTrue();
        assertThat(p.path("4_market_region").path("importer").isNull()).isTrue();
    }

    @Test
    void bestBeforeIsEnglishUpperCaseInThePlantTimeZone() {
        assertThat(ProofAssembler.bestBefore(Instant.parse("2027-06-21T10:00:00Z"), ZoneId.of("Asia/Jakarta"))).isEqualTo("21 JUN 2027");
        assertThat(ProofAssembler.bestBefore(Instant.parse("2027-06-21T18:00:00Z"), ZoneId.of("Asia/Jakarta"))).isEqualTo("22 JUN 2027");
        assertThat(ProofAssembler.bestBefore(Instant.parse("2027-01-05T10:00:00Z"), ZoneId.of("UTC"))).isEqualTo("05 JAN 2027");
        assertThat(ProofAssembler.bestBefore(null, ZoneId.of("UTC"))).isEmpty();
    }

    @Test
    void contentHashIgnoresMetaAndKeyOrderButNotValues() {
        ObjectNode a = domestic();
        Inputs later = new Inputs("ACTIVE", true, "DOMESTIC_ID", JSON.readTree(PackagingFixtures.LOKA_CONTENT), new ItemFacts("8990000000013"),
                new ComplianceFacts(true, "BPOM RI MD 000000000000"),
                new PlantFacts("TNG", "PT Surya Boga Nusantara", List.of("Sample Industrial Estate", "Tangerang 15710, Indonesia"), "SAMPLE-HALAL-TNG",
                        JSON.readTree("{\"id\":\"susu, kedelai\",\"en\":\"milk, soy\"}")),
                new Live("TNG 21DEC26 SAMPLE", "21 JUN 2027"), Instant.parse("2030-01-01T00:00:00Z"), UUID.randomUUID(), 9, UUID.randomUUID());
        ObjectNode b = ProofAssembler.assemble(later);
        assertThat(ProofAssembler.contentHash(a)).isEqualTo(ProofAssembler.contentHash(b)).matches("[0-9a-f]{64}");
        assertThat(a.path("proof_meta").path("content_hash").asString()).isEqualTo(ProofAssembler.contentHash(a));

        ObjectNode reordered = JSON.createObjectNode();
        List<String> keys = new ArrayList<>();
        a.propertyNames().forEach(keys::add);
        java.util.Collections.reverse(keys);
        keys.forEach(k -> reordered.set(k, a.get(k)));
        assertThat(ProofAssembler.contentHash(reordered)).isEqualTo(ProofAssembler.contentHash(a));

        ObjectNode changed = a.deepCopy();
        ((ObjectNode) changed.path("5_live_overprint")).put("best_before", "22 JUN 2027");
        assertThat(ProofAssembler.contentHash(changed)).isNotEqualTo(ProofAssembler.contentHash(a));
    }

    @Test
    void shapeMatchesTheExampleFixture() throws IOException {
        JsonNode example = JSON.readTree(Files.readString(EXAMPLE));
        assertThat(PackagingFixtures.paths(domestic())).isEqualTo(PackagingFixtures.paths(example));
    }
}
