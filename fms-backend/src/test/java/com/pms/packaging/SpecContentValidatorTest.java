package com.pms.packaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.platform.web.BusinessRuleException;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class SpecContentValidatorTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String LOKA = """
            {
              "brand": "LOKA", "layout_family": "BATIK_WHITE_GROUND_V1", "flavor_code": "ORIGINAL",
              "2_flavor_recipe": {
                "flavor_name": {"id": "Original", "en": "Original"},
                "ingredients_text": {"id": "Singkong, garam", "en": "Cassava, salt"},
                "allergens_bold": {"id": [], "en": []},
                "nutrition": {"serving_size": "30 g", "rows": [
                  {"label": {"id": "Energi total", "en": "Total energy"}, "per_100": "500 kkal", "per_serving": "150 kkal", "akg_pct": "8%"}]}},
              "3_pack_size": {"size_code": "30g", "net_weight_display": "30 g", "servings_per_pack": 1},
              "4_market_region": {
                "languages": ["id"],
                "regulatory": {"sni_standard_back": "SNI 01-4305-1996", "bpom_qr_payload": "https://example.test/bpom"},
                "handling_icons": ["RESEAL"],
                "consumer_care": {"id": "Hubungi kami", "en": "Call us"},
                "importer": null, "product_of": null}
            }""";

    private static ObjectNode loka() {
        return (ObjectNode) JSON.readTree(LOKA);
    }

    /** Sets a value at a JSON pointer such as "/4_market_region/languages". */
    private static ObjectNode set(ObjectNode root, String pointer, Object value) {
        int cut = pointer.lastIndexOf('/');
        ((ObjectNode) (cut == 0 ? root : root.at(pointer.substring(0, cut)))).set(pointer.substring(cut + 1), JSON.valueToTree(value));
        return root;
    }

    private static ObjectNode drop(ObjectNode root, String pointer) {
        int cut = pointer.lastIndexOf('/');
        ((ObjectNode) (cut == 0 ? root : root.at(pointer.substring(0, cut)))).remove(pointer.substring(cut + 1));
        return root;
    }

    private static ObjectNode export(ObjectNode root) {
        set(root, "/4_market_region/languages", List.of("en"));
        set(root, "/4_market_region/regulatory/sni_standard_back", null);
        set(root, "/4_market_region/regulatory/bpom_qr_payload", null);
        set(root, "/4_market_region/importer", "Sample Importer Pte Ltd");
        set(root, "/4_market_region/product_of", "Product of Indonesia");
        return root;
    }

    private static void rejects(String market, JsonNode content, String code) {
        assertThatThrownBy(() -> SpecContentValidator.validateShape(market, content))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(((BusinessRuleException) e).code()).isEqualTo(code));
    }

    @Test
    void completeDomesticContentPasses() {
        assertThatCode(() -> SpecContentValidator.validateShape("DOMESTIC_ID", loka())).doesNotThrowAnyException();
        assertThat(SpecContentValidator.missingForSubmit("DOMESTIC_ID", loka())).isEmpty();
    }

    @Test
    void completeExportContentPasses() {
        ObjectNode e = export(loka());
        assertThatCode(() -> SpecContentValidator.validateShape("EXPORT_SG", e)).doesNotThrowAnyException();
        assertThat(SpecContentValidator.missingForSubmit("EXPORT_SG", e)).isEmpty();
    }

    @Test
    void unknownKeysAreRejected() {
        ObjectNode typo = loka();
        JsonNode value = typo.get("2_flavor_recipe").get("ingredients_text");
        drop(typo, "/2_flavor_recipe/ingredients_text");
        set(typo, "/2_flavor_recipe/ingredient_text", value);
        rejects("DOMESTIC_ID", typo, "SPEC_CONTENT_INVALID");
        rejects("DOMESTIC_ID", set(loka(), "/2_flavor_recipe/nutrition/extra", "x"), "SPEC_CONTENT_INVALID");
        rejects("DOMESTIC_ID", set(loka(), "/4_market_region/regulatory/bpom_md", "BPOM RI MD 1"), "SPEC_CONTENT_INVALID");
        rejects("DOMESTIC_ID", set(loka(), "/surprise", 1), "SPEC_CONTENT_INVALID");
    }

    @Test
    void layoutAndBrandMustAgree() {
        rejects("DOMESTIC_ID", set(loka(), "/brand", "VELO"), "SPEC_CONTENT_INVALID");
        rejects("DOMESTIC_ID", set(loka(), "/layout_family", "NOPE_V1"), "SPEC_CONTENT_INVALID");
    }

    @Test
    void volumeFamilyNeedsVolumeDisplayAndTheOthersWeight() {
        ObjectNode teya = set(set(set(loka(), "/brand", "TEYA"), "/layout_family", "WRAP_LABEL_PET_V1"), "/flavor_code", "LYCHEE");
        rejects("DOMESTIC_ID", teya, "SPEC_CONTENT_INVALID");
        drop(teya, "/3_pack_size/net_weight_display");
        set(teya, "/3_pack_size/net_volume_display", "250 mL");
        assertThatCode(() -> SpecContentValidator.validateShape("DOMESTIC_ID", teya)).doesNotThrowAnyException();
        ObjectNode velo = set(set(loka(), "/brand", "VELO"), "/layout_family", "POP_ART_POUCH_V1");
        set(velo, "/3_pack_size/net_volume_display", "250 mL");
        rejects("DOMESTIC_ID", velo, "SPEC_CONTENT_INVALID");
    }

    @Test
    void shapeLimits() {
        rejects("DOMESTIC_ID", set(loka(), "/3_pack_size/servings_per_pack", 0), "SPEC_CONTENT_INVALID");
        rejects("DOMESTIC_ID", set(loka(), "/4_market_region/languages", List.of("id", "id")), "SPEC_CONTENT_INVALID");
        rejects("DOMESTIC_ID", set(loka(), "/4_market_region/languages", List.of("fr")), "SPEC_CONTENT_INVALID");
        rejects("DOMESTIC_ID", set(loka(), "/4_market_region/languages", List.of()), "SPEC_CONTENT_INVALID");
        rejects("DOMESTIC_ID", set(loka(), "/2_flavor_recipe/ingredients_text/id", "x".repeat(2001)), "SPEC_CONTENT_INVALID");
        rejects("DOMESTIC_ID", set(loka(), "/flavor_code", "lower case"), "SPEC_CONTENT_INVALID");
        rejects("RETAIL", loka(), "SPEC_CONTENT_INVALID");
    }

    @Test
    void exportMustNotCarryDomesticMarks() {
        rejects("EXPORT_SG", set(export(loka()), "/4_market_region/regulatory/sni_standard_back", "SNI 1"), "EXPORT_MARKS_PRESENT");
        rejects("EXPORT_SG", set(export(loka()), "/4_market_region/regulatory/bpom_qr_payload", "https://x"), "EXPORT_MARKS_PRESENT");
        assertThatCode(() -> SpecContentValidator.validateShape("EXPORT_SG", export(loka()))).doesNotThrowAnyException();
    }

    @Test
    void draftMayBeIncomplete() {
        ObjectNode draft = set(set(loka(), "/2_flavor_recipe/nutrition/rows", List.of()), "/4_market_region/handling_icons", List.of());
        assertThatCode(() -> SpecContentValidator.validateShape("DOMESTIC_ID", draft)).doesNotThrowAnyException();
    }

    @Test
    void submitNamesEveryMissingField() {
        ObjectNode bilingual = set(loka(), "/4_market_region/languages", List.of("id", "en"));
        set(bilingual, "/2_flavor_recipe/ingredients_text/en", "  ");
        assertThat(SpecContentValidator.missingForSubmit("DOMESTIC_ID", bilingual)).contains("ingredients_text.en");

        assertThat(SpecContentValidator.missingForSubmit("DOMESTIC_ID", set(loka(), "/2_flavor_recipe/nutrition/rows", List.of())))
                .contains("nutrition.rows");
        assertThat(SpecContentValidator.missingForSubmit("DOMESTIC_ID", set(loka(), "/4_market_region/handling_icons", List.of("WAT"))))
                .contains("handling_icons.WAT");
        assertThat(SpecContentValidator.missingForSubmit("DOMESTIC_ID", set(loka(), "/4_market_region/handling_icons", List.of())))
                .contains("handling_icons");
        assertThat(SpecContentValidator.missingForSubmit("DOMESTIC_ID", set(loka(), "/4_market_region/regulatory/bpom_qr_payload", null)))
                .contains("bpom_qr_payload");
        assertThat(SpecContentValidator.missingForSubmit("DOMESTIC_ID", set(loka(), "/4_market_region/regulatory/bpom_qr_payload", "q".repeat(301))))
                .contains("bpom_qr_payload");
        assertThat(SpecContentValidator.missingForSubmit("DOMESTIC_ID", set(loka(), "/4_market_region/regulatory/sni_standard_back", null)))
                .contains("sni_standard_back");
        assertThat(SpecContentValidator.missingForSubmit("DOMESTIC_ID", set(loka(), "/2_flavor_recipe/nutrition/serving_size", "")))
                .contains("nutrition.serving_size");
        assertThat(SpecContentValidator.missingForSubmit("DOMESTIC_ID", drop(loka(), "/2_flavor_recipe/nutrition/rows/0/akg_pct")))
                .contains("nutrition.rows[0].akg_pct");
        assertThat(SpecContentValidator.missingForSubmit("EXPORT_SG", set(export(loka()), "/4_market_region/importer", null)))
                .contains("importer");
        assertThat(SpecContentValidator.missingForSubmit("EXPORT_SG", set(export(loka()), "/4_market_region/product_of", null)))
                .contains("product_of");
        assertThat(SpecContentValidator.missingForSubmit("EXPORT_SG", drop(export(loka()), "/2_flavor_recipe/nutrition/rows/0/per_100")))
                .contains("nutrition.rows[0].per_100");
    }

    @Test
    void knowsTheThreeLayoutFamilies() {
        assertThat(LayoutFamilies.codes()).containsExactly("POP_ART_POUCH_V1", "BATIK_WHITE_GROUND_V1", "WRAP_LABEL_PET_V1");
        assertThat(LayoutFamilies.find("WRAP_LABEL_PET_V1")).hasValueSatisfying(f -> {
            assertThat(f.brand()).isEqualTo("TEYA");
            assertThat(f.volume()).isTrue();
        });
        assertThat(LayoutFamilies.find("BATIK_WHITE_GROUND_V1").orElseThrow().volume()).isFalse();
        assertThat(LayoutFamilies.find("NOPE")).isEmpty();
    }
}
