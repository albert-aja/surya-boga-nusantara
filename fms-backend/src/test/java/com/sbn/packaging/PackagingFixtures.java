package com.sbn.packaging;

import java.util.TreeSet;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Shared test data for the packaging ITs. */
final class PackagingFixtures {

    /** A complete Domestic Loka / Original content. */
    static final String LOKA_CONTENT = """
            {
              "brand": "LOKA", "layout_family": "BATIK_WHITE_GROUND_V1", "flavor_code": "ORIGINAL",
              "2_flavor_recipe": {
                "flavor_name": {"id": "Original", "en": "Original"},
                "ingredients_text": {"id": "Singkong, **kelapa**, garam", "en": "Cassava, **coconut**, salt"},
                "allergens_bold": {"id": ["Kelapa"], "en": ["Coconut"]},
                "nutrition": {"serving_size": "30 g", "rows": [
                  {"label": {"id": "Energi total", "en": "Total energy"}, "per_100": "500 kkal", "per_serving": "150 kkal", "akg_pct": "8%"}]}},
              "3_pack_size": {"size_code": "30g", "net_weight_display": "30 g", "servings_per_pack": 1},
              "4_market_region": {
                "languages": ["id"],
                "regulatory": {"sni_standard_back": "SNI 01-4305-1996", "bpom_qr_payload": "https://example.test/bpom"},
                "handling_icons": ["RESEAL", "DRY_PLACE"],
                "consumer_care": {"id": "Hubungi kami", "en": "Call us"},
                "importer": null, "product_of": null}
            }""";

    /** The same pack as an Export (SG) spec: English only, no Domestic marks, importer set. */
    static final String LOKA_EXPORT_CONTENT = LOKA_CONTENT
            .replace("\"languages\": [\"id\"]", "\"languages\": [\"en\"]")
            .replace("\"regulatory\": {\"sni_standard_back\": \"SNI 01-4305-1996\", \"bpom_qr_payload\": \"https://example.test/bpom\"}",
                    "\"regulatory\": {\"sni_standard_back\": null, \"bpom_qr_payload\": null}")
            .replace("\"importer\": null, \"product_of\": null", "\"importer\": \"Sample Importer Pte Ltd\", \"product_of\": \"Product of Indonesia\"");

    private PackagingFixtures() { }

    /** Dotted key paths of a JSON tree; arrays contribute "[]" and the union of their elements. */
    static TreeSet<String> paths(JsonNode node) {
        TreeSet<String> out = new TreeSet<>();
        collect(node, "", out);
        return out;
    }

    private static void collect(JsonNode node, String prefix, TreeSet<String> out) {
        if (node.isObject()) {
            for (var e : node.properties()) collect(e.getValue(), prefix.isEmpty() ? e.getKey() : prefix + "." + e.getKey(), out);
        } else if (node.isArray()) {
            if (node.isEmpty()) out.add(prefix + "[]");
            for (JsonNode child : node) collect(child, prefix + "[]", out);
        } else {
            out.add(prefix);
        }
    }

    static String withCheck(String base12) {
        int sum = 0;
        for (int i = 0; i < 12; i++) sum += (base12.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        return base12 + (10 - (sum % 10)) % 10;
    }

    /** A valid EAN-13 that differs for each n. */
    static String gtin(int n) {
        return withCheck("899" + String.format("%09d", n));
    }

    static String createBody(UUID itemId, String market, String content) {
        return """
                {"itemId":"%s","market":"%s","effectiveFrom":"2026-12-23","sample":true,"content":%s}""".formatted(itemId, market, content);
    }

    static String versionBody(String content) {
        return """
                {"effectiveFrom":"2026-12-24","sample":true,"content":%s}""".formatted(content);
    }
}
