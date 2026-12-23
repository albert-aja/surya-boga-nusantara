package com.pms.devseed;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Development data for the packaging module: 42 finished-good items (Velo, Loka, Teya), an ACTIVE sample spec for each in
 * Domestic and Export_SG, and a sample plant print profile for each existing factory coded TNG, NGW, SMK, BJM or MKS.
 * <p>
 * Everything is sample text: nothing here is a real regulatory value, and every row says so ({@code sample = true}).
 * It runs only with the {@code dev-seed} profile and is safe to run again.
 * <p>
 * Dev-only exception to the module boundaries: it writes the item, compliance and packaging tables with JDBC and
 * depends on no packaging class, so the production modules stay free of it. It never creates a factory.
 */
@Profile("dev-seed")
@Component
public class PackagingDevSeed implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(PackagingDevSeed.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final UUID SEED_USER = UUID.fromString("00000000-0000-0000-0000-00000000d5ed");

    private record Size(String code, String display, int servings, String serving) { }

    private record Brand(String name, String layout, String sni, boolean volume, List<String[]> flavors, List<Size> sizes) { }

    private static final List<Brand> BRANDS = List.of(
            new Brand("VELO", "POP_ART_POUCH_V1", "SNI 4031:2018", false,
                    List.of(f("CHEESE", "Cheese"), f("SALT_PEPPER", "Salt & Pepper"), f("SEAWEED", "Seaweed"), f("BBQ", "BBQ")),
                    List.of(new Size("25g", "25 g", 1, "25 g"), new Size("65g", "65 g", 2, "32.5 g"), new Size("160g", "160 g", 5, "32 g"))),
            new Brand("LOKA", "BATIK_WHITE_GROUND_V1", "SNI 01-4305-1996", false,
                    List.of(f("ORIGINAL", "Original"), f("JAGUNG_BAKAR", "Jagung Bakar"), f("RENDANG", "Rendang"), f("KERAK_TELOR", "Kerak Telor"), f("DAUN_JERUK", "Daun Jeruk")),
                    List.of(new Size("30g", "30 g", 1, "30 g"), new Size("60g", "60 g", 2, "30 g"), new Size("180g", "180 g", 6, "30 g"))),
            new Brand("TEYA", "WRAP_LABEL_PET_V1", "SNI 3143:2025", true,
                    List.of(f("APPLE_TEA", "Apple Tea"), f("LYCHEE", "Lychee"), f("HONEY_LEMON", "Honey Lemon"), f("UNSWEETENED_JASMINE", "Unsweetened Jasmine"), f("JASMINE_ORIGINAL", "Jasmine Original")),
                    List.of(new Size("250mL", "250 mL", 1, "250 mL"), new Size("450mL", "450 mL", 2, "225 mL"), new Size("1.5L", "1.5 L", 6, "250 mL"))));

    private static final Map<String, String> PLANT_TOWNS = Map.of(
            "TNG", "Tangerang 15710, Indonesia", "NGW", "Ngawi 63281, Indonesia", "SMK", "Sei Mangkei 21183, Indonesia",
            "BJM", "Banjarmasin 70111, Indonesia", "MKS", "Makassar 90242, Indonesia");
    private static final List<String> PLANT_CODES = List.of("TNG", "NGW", "SMK", "BJM", "MKS");

    private static final String[][] NUTRITION = {
            {"Energi total", "Total energy", "500 kkal", "150 kkal", "8%"},
            {"Lemak total", "Total fat", "27 g", "8 g", "12%"},
            {"Karbohidrat total", "Total carbohydrate", "57 g", "17 g", "5%"},
            {"Protein", "Protein", "3 g", "1 g", "2%"},
            {"Gula", "Sugars", "2 g", "0.5 g", "—"},
            {"Garam (Natrium)", "Salt (Sodium)", "370 mg", "110 mg", "7%"}};

    private final JdbcTemplate jdbc;

    PackagingDevSeed(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static String[] f(String code, String name) {
        return new String[] {code, name};
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int brandNo = 0;
        for (Brand brand : BRANDS) {
            brandNo++;
            for (int fi = 0; fi < brand.flavors().size(); fi++) {
                for (int si = 0; si < brand.sizes().size(); si++) {
                    seedPack(brand, brandNo, brand.flavors().get(fi), fi, brand.sizes().get(si), si);
                }
            }
        }
        seedPlantProfiles();
    }

    private void seedPack(Brand brand, int brandNo, String[] flavor, int flavorIndex, Size size, int sizeIndex) {
        String code = brand.name() + "-" + flavor[0] + "-" + size.code().toUpperCase();
        String name = capitalised(brand.name()) + " " + flavor[1] + " " + size.display();
        UUID item = jdbc.queryForList("select id from item.item where upper(code) = ?", UUID.class, code).stream().findFirst().orElseGet(() -> {
            UUID id = UUID.randomUUID();
            jdbc.update("""
                    insert into item.item(id, code, name, kind, base_uom, is_lot_tracked, shelf_life_days, gtin, is_manufactured, status)
                    values (?, ?, ?, 'FINISHED_GOOD', 'PCS', true, 180, ?, true, 'ACTIVE')""", id, code, name, gtin(brandNo, flavorIndex, sizeIndex));
            return id;
        });
        jdbc.update("insert into compliance.item_compliance(item_id, halal_required) values (?, true) on conflict (item_id) do nothing", item);
        jdbc.update("insert into compliance.item_release_rule(item_id, bpom_reg_no) values (?, 'BPOM RI MD 000000000000') on conflict (item_id) do nothing", item);
        seedSpec(item, "DOMESTIC_ID", content(brand, flavor, size, true));
        seedSpec(item, "EXPORT_SG", content(brand, flavor, size, false));
    }

    private void seedSpec(UUID item, String market, String content) {
        UUID spec = jdbc.queryForList("select id from packaging.spec where item_id = ? and market = ?", UUID.class, item, market).stream().findFirst().orElseGet(() -> {
            UUID id = UUID.randomUUID();
            jdbc.update("insert into packaging.spec(id, item_id, market, created_by) values (?, ?, ?, ?)", id, item, market, SEED_USER);
            return id;
        });
        if (jdbc.queryForObject("select count(*) from packaging.spec_version where spec_id = ?", Integer.class, spec) > 0) return;
        UUID version = UUID.randomUUID();
        jdbc.update("""
                insert into packaging.spec_version(id, spec_id, version_no, status, sample, content, effective_from, created_by)
                values (?, ?, 1, 'ACTIVE', true, ?::jsonb, current_date, ?)""", version, spec, content, SEED_USER);
        jdbc.update("update packaging.spec set current_version_id = ? where id = ?", version, spec);
    }

    private void seedPlantProfiles() {
        for (String code : PLANT_CODES) {
            List<UUID> factories = jdbc.queryForList("select id from org.factory where code = ?", UUID.class, code);
            if (factories.isEmpty()) {
                LOG.info("Dev seed: no factory coded {}, no plant print profile seeded for it", code);
                continue;
            }
            UUID factory = factories.get(0);
            boolean taken = jdbc.queryForObject(
                    "select count(*) from packaging.plant_profile where status = 'ACTIVE' and (factory_id = ? or plant_code = ?)", Integer.class, factory, code) > 0;
            if (taken) continue;
            int next = jdbc.queryForObject("select coalesce(max(version_no), 0) + 1 from packaging.plant_profile where factory_id = ?", Integer.class, factory);
            ArrayNode lines = JSON.createArrayNode().add("Sample Industrial Estate").add(PLANT_TOWNS.get(code));
            ObjectNode allergens = JSON.createObjectNode().put("id", "susu, kedelai, dan gandum").put("en", "milk, soy, and wheat");
            jdbc.update("""
                    insert into packaging.plant_profile(id, factory_id, plant_code, version_no, status, sample, company_name, address_lines, halal_cert_id,
                                                        shared_line_allergens, effective_from, created_by)
                    values (?, ?, ?, ?, 'ACTIVE', true, 'PT Surya Boga Nusantara', ?::jsonb, ?, ?::jsonb, current_date, ?)""",
                    UUID.randomUUID(), factory, code, next, lines.toString(), "SAMPLE-HALAL-" + code, allergens.toString(), SEED_USER);
        }
    }

    /** The sample content of one pack, in the shape of a spec version; mirrors the web layout lab's samples. */
    private static String content(Brand brand, String[] flavor, Size size, boolean domestic) {
        ObjectNode c = JSON.createObjectNode();
        c.put("brand", brand.name()).put("layout_family", brand.layout()).put("flavor_code", flavor[0]);

        ObjectNode recipe = c.putObject("2_flavor_recipe");
        recipe.putObject("flavor_name").put("id", flavor[1]).put("en", flavor[1]);
        recipe.putObject("ingredients_text")
                .put("id", "SAMPLE: bahan contoh " + flavor[1] + ", **Kelapa** contoh, garam, penguat rasa.")
                .put("en", "SAMPLE: sample ingredients for " + flavor[1] + ", **coconut** sample, salt, flavour enhancer.");
        ObjectNode bold = recipe.putObject("allergens_bold");
        bold.putArray("id").add("Kelapa");
        bold.putArray("en").add("Coconut");
        ObjectNode nutrition = recipe.putObject("nutrition");
        nutrition.put("serving_size", size.serving());
        ArrayNode rows = nutrition.putArray("rows");
        for (String[] r : NUTRITION) {
            ObjectNode row = rows.addObject();
            row.putObject("label").put("id", r[0]).put("en", r[1]);
            row.put("per_100", r[2]).put("per_serving", r[3]).put("akg_pct", r[4]);
        }

        ObjectNode pack = c.putObject("3_pack_size");
        pack.put("size_code", size.code());
        pack.put(brand.volume() ? "net_volume_display" : "net_weight_display", size.display());
        pack.put("servings_per_pack", size.servings());

        ObjectNode region = c.putObject("4_market_region");
        region.putArray("languages").add(domestic ? "id" : "en");
        ObjectNode reg = region.putObject("regulatory");
        if (domestic) {
            reg.put("sni_standard_back", brand.sni()).put("bpom_qr_payload", "https://example.test/bpom-sample/000000000000");
        } else {
            reg.putNull("sni_standard_back").putNull("bpom_qr_payload");
        }
        ArrayNode handling = region.putArray("handling_icons");
        (brand.volume() ? List.of("SHAKE", "COLD", "BIN") : List.of("RESEAL", "DRY_PLACE", "BIN")).forEach(handling::add);
        region.putObject("consumer_care").put("id", "Layanan konsumen: contoh@example.test").put("en", "Consumer care: sample@example.test");
        if (domestic) region.putNull("importer").putNull("product_of");
        else region.put("importer", "Sample Importer Pte Ltd, Singapore").put("product_of", "Product of Indonesia");
        return c.toString();
    }

    /** A valid EAN-13 sample code, unique per brand, flavor and size; the same scheme as the web samples. */
    static String gtin(int brandNo, int flavorIndex, int sizeIndex) {
        String base = String.format("899%d%02d%d00000", brandNo, flavorIndex, sizeIndex);
        int sum = 0;
        for (int i = 0; i < 12; i++) sum += (base.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        return base + (10 - sum % 10) % 10;
    }

    private static String capitalised(String s) {
        return s.charAt(0) + s.substring(1).toLowerCase();
    }
}
