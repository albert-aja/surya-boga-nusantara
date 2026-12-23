package com.pms.packaging;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Puts the 5-layer pack payload together from facts the caller has already read. Pure: it reads and checks nothing.
 * The keys and their order are those of the web type {@code FlatPrintPayload}; {@code proof_meta} is the only extra.
 */
final class ProofAssembler {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final DateTimeFormatter BEST_BEFORE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

    record ItemFacts(String gtin) { }

    record ComplianceFacts(boolean halalRequired, String bpomRegNo) { }

    record PlantFacts(String plantCode, String companyName, List<String> addressLines, String halalCertId, JsonNode sharedLineAllergens) { }

    record Live(String kodeProduksi, String bestBefore) { }

    /** {@code specStatus} is the raw status of the version; only ACTIVE becomes "ACTIVE" in the payload. */
    record Inputs(String specStatus, boolean sample, String market, JsonNode content, ItemFacts item, ComplianceFacts compliance,
                  PlantFacts plant, Live live, Instant generatedAt, UUID specId, int versionNo, UUID plantFactoryId) { }

    private ProofAssembler() { }

    static ObjectNode assemble(Inputs in) {
        JsonNode content = in.content();
        boolean domestic = SpecContentValidator.isDomestic(in.market());
        ObjectNode p = JSON.createObjectNode();
        p.put("spec_status", "ACTIVE".equals(in.specStatus()) ? "ACTIVE" : "DRAFT");
        p.put("sample", in.sample());
        p.put("brand", content.path("brand").asString(""));
        p.put("layout_family", content.path("layout_family").asString(""));
        p.put("flavor_code", content.path("flavor_code").asString(""));
        p.put("market", in.market());
        putText(p, "gtin", in.item().gtin());

        ObjectNode plant = p.putObject("1_plant");
        plant.put("plant_code", in.plant().plantCode());
        plant.put("name", in.plant().companyName());
        ArrayNode lines = plant.putArray("address_lines");
        in.plant().addressLines().forEach(lines::add);
        putText(plant, "halal_cert_id", in.plant().halalCertId());
        plant.set("shared_line_allergens", object(in.plant().sharedLineAllergens()));

        JsonNode recipe = content.path("2_flavor_recipe");
        ObjectNode r = p.putObject("2_flavor_recipe");
        r.set("flavor_name", object(recipe.path("flavor_name")));
        r.set("ingredients_text", object(recipe.path("ingredients_text")));
        r.set("allergens_bold", object(recipe.path("allergens_bold")));
        ObjectNode nutrition = r.putObject("nutrition");
        nutrition.put("serving_size", recipe.path("nutrition").path("serving_size").asString(""));
        nutrition.set("rows", array(recipe.path("nutrition").path("rows")));

        p.set("3_pack_size", object(content.path("3_pack_size")));

        JsonNode region = content.path("4_market_region");
        ObjectNode m = p.putObject("4_market_region");
        m.set("languages", array(region.path("languages")));
        ObjectNode reg = m.putObject("regulatory");
        reg.put("show_halal_front", in.compliance().halalRequired());
        // Domestic-only marks never leave the server on an Export pack, whatever is stored.
        putText(reg, "bpom_md", domestic ? in.compliance().bpomRegNo() : null);
        putText(reg, "sni_standard_back", domestic ? textOrNull(region.path("regulatory").path("sni_standard_back")) : null);
        putText(reg, "bpom_qr_payload", domestic ? textOrNull(region.path("regulatory").path("bpom_qr_payload")) : null);
        m.set("handling_icons", array(region.path("handling_icons")));
        m.set("consumer_care", object(region.path("consumer_care")));
        putText(m, "importer", textOrNull(region.path("importer")));
        putText(m, "product_of", textOrNull(region.path("product_of")));

        ObjectNode live = p.putObject("5_live_overprint");
        live.put("kode_produksi", in.live().kodeProduksi());
        live.put("best_before", in.live().bestBefore());

        ObjectNode meta = p.putObject("proof_meta");
        meta.put("spec_id", in.specId().toString());
        meta.put("version_no", in.versionNo());
        meta.put("plant_factory_id", in.plantFactoryId().toString());
        meta.put("content_hash", contentHash(p));
        meta.put("generated_at", in.generatedAt().toString());
        return p;
    }

    /** "21 JUN 2027" in the given zone; empty when there is no expiry. */
    static String bestBefore(Instant expiresAt, ZoneId zone) {
        return expiresAt == null ? "" : BEST_BEFORE.withZone(zone).format(expiresAt).toUpperCase(Locale.ROOT);
    }

    /** SHA-256 of the payload without proof_meta, with keys sorted at every level, so it depends on the content only. */
    static String contentHash(ObjectNode payload) {
        ObjectNode copy = payload.deepCopy();
        copy.remove("proof_meta");
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical(copy).toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JsonNode canonical(JsonNode node) {
        if (node.isObject()) {
            TreeSet<String> keys = new TreeSet<>();
            node.propertyNames().forEach(keys::add);
            ObjectNode out = JSON.createObjectNode();
            keys.forEach(k -> out.set(k, canonical(node.get(k))));
            return out;
        }
        if (node.isArray()) {
            ArrayNode out = JSON.createArrayNode();
            node.forEach(c -> out.add(canonical(c)));
            return out;
        }
        return node;
    }

    private static ObjectNode object(JsonNode n) {
        return n != null && n.isObject() ? ((ObjectNode) n).deepCopy() : JSON.createObjectNode();
    }

    private static ArrayNode array(JsonNode n) {
        return n != null && n.isArray() ? ((ArrayNode) n).deepCopy() : JSON.createArrayNode();
    }

    private static String textOrNull(JsonNode n) {
        return n == null || n.isNull() || n.isMissingNode() ? null : n.asString(null);
    }

    private static void putText(ObjectNode node, String key, String value) {
        if (value == null) node.putNull(key);
        else node.put(key, value);
    }
}
