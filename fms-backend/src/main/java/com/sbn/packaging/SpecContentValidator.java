package com.sbn.packaging;

import com.sbn.platform.web.BusinessRuleException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * Rules for the content of a packaging spec version. {@link #validateShape} runs on every save, so a draft may be
 * unfinished but never malformed; {@link #missingForSubmit} lists what is still missing before it can go to review.
 */
final class SpecContentValidator {

    static final Set<String> KNOWN_HANDLING = Set.of("RESEAL", "DRY_PLACE", "BIN", "COLD", "SHAKE");
    static final int QR_MAX_CHARS = 300;

    private static final Pattern MARKET = Pattern.compile("^(DOMESTIC_ID|EXPORT_[A-Z]{2})$");
    private static final Pattern FLAVOR = Pattern.compile("^[A-Z0-9_]{2,40}$");
    private static final Set<String> LANGS = Set.of("id", "en");
    private static final int TEXT_MAX = 2000;
    private static final int DISPLAY_MAX = 20;

    private SpecContentValidator() { }

    static boolean isDomestic(String market) {
        return "DOMESTIC_ID".equals(market);
    }

    /** Shape only: keys, types, lengths, layout and brand, the weight or volume display, languages and the Export marks. */
    static void validateShape(String market, JsonNode content) {
        if (market == null || !MARKET.matcher(market).matches()) throw invalid("market must be DOMESTIC_ID or EXPORT_ plus two capital letters");
        if (content == null || !content.isObject()) throw invalid("content must be an object");
        onlyKeys(content, "content", "brand", "layout_family", "flavor_code", "2_flavor_recipe", "3_pack_size", "4_market_region");
        for (String key : List.of("brand", "layout_family", "flavor_code", "2_flavor_recipe", "3_pack_size", "4_market_region")) {
            if (!content.has(key) || content.get(key).isNull()) throw invalid(key + " is required");
        }
        String family = text(content, "layout_family", "layout_family", DISPLAY_MAX * 2);
        LayoutFamilies.Family f = LayoutFamilies.find(family).orElseThrow(() -> invalid("layout_family " + family + " is not a known layout"));
        if (!f.brand().equals(text(content, "brand", "brand", DISPLAY_MAX))) throw invalid("brand must be " + f.brand() + " for layout " + family);
        if (!FLAVOR.matcher(text(content, "flavor_code", "flavor_code", 40)).matches()) throw invalid("flavor_code must be capital letters, digits and underscores");

        recipe(content.get("2_flavor_recipe"));
        packSize(content.get("3_pack_size"), f.volume());
        List<String> languages = region(content.get("4_market_region"));
        if (languages.isEmpty()) throw invalid("4_market_region.languages needs one or two languages");

        JsonNode reg = content.get("4_market_region").path("regulatory");
        if (!isDomestic(market) && (present(reg, "sni_standard_back") || present(reg, "bpom_qr_payload"))) {
            throw new BusinessRuleException("EXPORT_MARKS_PRESENT",
                    "An Export spec must not carry sni_standard_back or bpom_qr_payload (Domestic-only marks)");
        }
    }

    /** Names of the fields a submit still needs; empty when the content is complete. */
    static List<String> missingForSubmit(String market, JsonNode content) {
        Set<String> missing = new LinkedHashSet<>();
        boolean domestic = isDomestic(market);
        JsonNode recipe = content.path("2_flavor_recipe");
        JsonNode region = content.path("4_market_region");
        List<String> languages = new ArrayList<>();
        region.path("languages").forEach(l -> languages.add(l.asText()));

        for (String lang : languages) {
            if (blank(recipe.path("ingredients_text").path(lang))) missing.add("ingredients_text." + lang);
            if (blank(region.path("consumer_care").path(lang))) missing.add("consumer_care." + lang);
        }
        JsonNode nutrition = recipe.path("nutrition");
        if (blank(nutrition.path("serving_size"))) missing.add("nutrition.serving_size");
        JsonNode rows = nutrition.path("rows");
        if (!rows.isArray() || rows.isEmpty()) {
            missing.add("nutrition.rows");
        } else {
            String primary = languages.isEmpty() ? "id" : languages.get(0);
            for (int i = 0; i < rows.size(); i++) {
                JsonNode row = rows.get(i);
                String at = "nutrition.rows[" + i + "].";
                if (blank(row.path("label").path(primary))) missing.add(at + "label");
                if (blank(row.path("per_serving"))) missing.add(at + "per_serving");
                if (domestic && blank(row.path("akg_pct"))) missing.add(at + "akg_pct");
                if (!domestic && blank(row.path("per_100"))) missing.add(at + "per_100");
            }
        }
        JsonNode icons = region.path("handling_icons");
        if (!icons.isArray() || icons.isEmpty()) missing.add("handling_icons");
        else icons.forEach(c -> { if (!KNOWN_HANDLING.contains(c.asText())) missing.add("handling_icons." + c.asText()); });

        if (domestic) {
            JsonNode reg = region.path("regulatory");
            if (blank(reg.path("sni_standard_back"))) missing.add("sni_standard_back");
            JsonNode qr = reg.path("bpom_qr_payload");
            if (blank(qr) || qr.asText().length() > QR_MAX_CHARS) missing.add("bpom_qr_payload");
        } else {
            if (blank(region.path("importer"))) missing.add("importer");
            if (blank(region.path("product_of"))) missing.add("product_of");
        }
        return List.copyOf(missing);
    }

    // ------------------------------------------------------------ shape pieces
    private static void recipe(JsonNode r) {
        object(r, "2_flavor_recipe");
        onlyKeys(r, "2_flavor_recipe", "flavor_name", "ingredients_text", "allergens_bold", "nutrition");
        localized(r.get("flavor_name"), "flavor_name", DISPLAY_MAX * 5);
        localized(r.get("ingredients_text"), "ingredients_text", TEXT_MAX);
        JsonNode allergens = r.get("allergens_bold");
        if (allergens != null && !allergens.isNull()) {
            object(allergens, "allergens_bold");
            onlyKeys(allergens, "allergens_bold", "id", "en");
            for (String lang : LANGS) {
                JsonNode list = allergens.get(lang);
                if (list == null || list.isNull()) continue;
                if (!list.isArray()) throw invalid("allergens_bold." + lang + " must be a list");
                list.forEach(a -> { if (!a.isTextual() || a.asText().length() > DISPLAY_MAX * 5) throw invalid("allergens_bold." + lang + " entries must be short text"); });
            }
        }
        JsonNode n = r.get("nutrition");
        if (n == null || n.isNull()) return;
        object(n, "nutrition");
        onlyKeys(n, "nutrition", "serving_size", "rows");
        shortText(n, "serving_size", "nutrition.serving_size");
        JsonNode rows = n.get("rows");
        if (rows == null || rows.isNull()) return;
        if (!rows.isArray()) throw invalid("nutrition.rows must be a list");
        for (JsonNode row : rows) {
            object(row, "nutrition row");
            onlyKeys(row, "nutrition row", "label", "per_100", "per_serving", "akg_pct");
            localized(row.get("label"), "nutrition row label", DISPLAY_MAX * 5);
            for (String k : List.of("per_100", "per_serving", "akg_pct")) shortText(row, k, "nutrition row " + k);
        }
    }

    private static void packSize(JsonNode p, boolean volume) {
        object(p, "3_pack_size");
        onlyKeys(p, "3_pack_size", "size_code", "net_weight_display", "net_volume_display", "servings_per_pack");
        if (blank(p.get("size_code"))) throw invalid("3_pack_size.size_code is required");
        shortText(p, "size_code", "3_pack_size.size_code");
        String needed = volume ? "net_volume_display" : "net_weight_display";
        String other = volume ? "net_weight_display" : "net_volume_display";
        if (blank(p.get(needed))) throw invalid("3_pack_size." + needed + " is required for this layout");
        if (present(p, other)) throw invalid("3_pack_size." + other + " does not belong to this layout");
        shortText(p, needed, "3_pack_size." + needed);
        JsonNode s = p.get("servings_per_pack");
        if (s == null || !s.isIntegralNumber() || s.asInt() < 1) throw invalid("3_pack_size.servings_per_pack must be a whole number of at least 1");
    }

    /** Returns the declared languages. */
    private static List<String> region(JsonNode m) {
        object(m, "4_market_region");
        onlyKeys(m, "4_market_region", "languages", "regulatory", "handling_icons", "consumer_care", "importer", "product_of");
        JsonNode langs = m.get("languages");
        if (langs == null || !langs.isArray()) throw invalid("4_market_region.languages must be a list");
        List<String> out = new ArrayList<>();
        for (JsonNode l : langs) {
            if (!l.isTextual() || !LANGS.contains(l.asText())) throw invalid("languages may only contain id and en");
            if (out.contains(l.asText())) throw invalid("languages must not repeat");
            out.add(l.asText());
        }
        if (out.size() > 2) throw invalid("languages has at most two entries");
        JsonNode reg = m.get("regulatory");
        if (reg != null && !reg.isNull()) {
            object(reg, "regulatory");
            onlyKeys(reg, "regulatory", "sni_standard_back", "bpom_qr_payload");
            shortText(reg, "sni_standard_back", "regulatory.sni_standard_back", TEXT_MAX);
            shortText(reg, "bpom_qr_payload", "regulatory.bpom_qr_payload", TEXT_MAX);
        }
        JsonNode icons = m.get("handling_icons");
        if (icons != null && !icons.isNull()) {
            if (!icons.isArray()) throw invalid("handling_icons must be a list");
            icons.forEach(i -> { if (!i.isTextual() || i.asText().length() > DISPLAY_MAX * 2) throw invalid("handling_icons entries must be short text"); });
        }
        localized(m.get("consumer_care"), "consumer_care", TEXT_MAX);
        shortText(m, "importer", "importer", TEXT_MAX);
        shortText(m, "product_of", "product_of", TEXT_MAX);
        return out;
    }

    // ------------------------------------------------------------ helpers
    private static void localized(JsonNode n, String name, int max) {
        if (n == null || n.isNull()) return;
        object(n, name);
        onlyKeys(n, name, "id", "en");
        for (String lang : LANGS) shortText(n, lang, name + "." + lang, max);
    }

    private static void shortText(JsonNode parent, String key, String name) {
        shortText(parent, key, name, DISPLAY_MAX);
    }

    private static void shortText(JsonNode parent, String key, String name, int max) {
        JsonNode v = parent.get(key);
        if (v == null || v.isNull()) return;
        if (!v.isTextual()) throw invalid(name + " must be text");
        if (v.asText().length() > max) throw invalid(name + " is longer than " + max + " characters");
    }

    private static String text(JsonNode parent, String key, String name, int max) {
        JsonNode v = parent.get(key);
        if (v == null || !v.isTextual()) throw invalid(name + " must be text");
        if (v.asText().length() > max) throw invalid(name + " is longer than " + max + " characters");
        return v.asText();
    }

    private static void object(JsonNode n, String name) {
        if (n == null || !n.isObject()) throw invalid(name + " must be an object");
    }

    private static void onlyKeys(JsonNode node, String name, String... allowed) {
        Set<String> ok = Set.of(allowed);
        for (Map.Entry<String, JsonNode> e : node.properties()) {
            if (!ok.contains(e.getKey())) throw invalid("unknown field '" + e.getKey() + "' in " + name);
        }
    }

    private static boolean present(JsonNode parent, String key) {
        JsonNode v = parent == null ? null : parent.get(key);
        return v != null && !v.isNull();
    }

    private static boolean blank(JsonNode n) {
        return n == null || n.isMissingNode() || n.isNull() || (n.isTextual() && n.asText().isBlank());
    }

    private static BusinessRuleException invalid(String message) {
        return new BusinessRuleException("SPEC_CONTENT_INVALID", message);
    }
}
