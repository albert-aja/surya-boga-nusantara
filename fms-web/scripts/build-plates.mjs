#!/usr/bin/env node
// Builds the optimized flat print plates (webp) and the plate manifest from the source images.
// Usage: npm run build:plates [-- --src <folder with velo/, loka/, teya/>]
import { createHash } from "node:crypto";
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import path from "node:path";
import sharp from "sharp";

const root = path.resolve(import.meta.dirname, "..");
const argIndex = process.argv.indexOf("--src");
const srcRoot = argIndex >= 0 ? path.resolve(process.argv[argIndex + 1]) : path.resolve(root, "../assets/products/flat-print");
const outRoot = path.join(root, "public/plates");
const manifestPath = path.join(root, "src/features/flatprint/plates/plates.manifest.json");

const dual = (stem) => ({ front: `${stem}_front.jpeg`, back: `${stem}_back.jpeg` });

/** brand folder, layout family, and flavor code with its source files (panel -> file name). */
const TABLE = [
  { brand: "VELO", dir: "velo", family: "POP_ART_POUCH_V1", flavors: [
    ["CHEESE", dual("cheese")], ["SALT_PEPPER", dual("salt_pepper")], ["SEAWEED", dual("seaweed")], ["BBQ", dual("bbq")] ] },
  { brand: "LOKA", dir: "loka", family: "BATIK_WHITE_GROUND_V1", flavors: [
    ["ORIGINAL", dual("original")], ["JAGUNG_BAKAR", dual("jagung")], ["RENDANG", dual("rendang")],
    ["KERAK_TELOR", dual("kerak_telor")], ["DAUN_JERUK", dual("daun_jeruk")] ] },
  { brand: "TEYA", dir: "teya", family: "WRAP_LABEL_PET_V1", flavors: [
    ["APPLE_TEA", { wrap: "apple.jpeg" }], ["LYCHEE", { wrap: "lychee.jpeg" }], ["HONEY_LEMON", { wrap: "honey_lemon.jpeg" }],
    ["UNSWEETENED_JASMINE", { wrap: "unsweetened_jasmine.jpeg" }], ["JASMINE_ORIGINAL", { wrap: "jasmine.jpeg" }] ] },
];

const sha256 = (bytes) => createHash("sha256").update(bytes).digest("hex");

const plates = [];
for (const { brand, dir, family, flavors } of TABLE) {
  mkdirSync(path.join(outRoot, dir), { recursive: true });
  for (const [flavor, panels] of flavors) {
    const files = {};
    for (const [panel, sourceName] of Object.entries(panels)) {
      const source = readFileSync(path.join(srcRoot, dir, sourceName));
      const { data, info } = await sharp(source).webp({ quality: 82 }).toBuffer({ resolveWithObject: true });
      const rel = `${dir}/${flavor.toLowerCase()}_${panel}.webp`;
      writeFileSync(path.join(outRoot, rel), data);
      files[panel] = { path: rel, width: info.width, height: info.height, sha256: sha256(data), source_sha256: sha256(source) };
      console.log(`${rel}  ${info.width}x${info.height}  ${(data.length / 1024).toFixed(0)} KB`);
    }
    plates.push({ brand, flavor_code: flavor, layout_family: family, status: "MOCK", files });
  }
}
writeFileSync(manifestPath, JSON.stringify({ plates }, null, 2) + "\n");
console.log(`wrote ${plates.length} plates to ${path.relative(root, manifestPath)}`);
