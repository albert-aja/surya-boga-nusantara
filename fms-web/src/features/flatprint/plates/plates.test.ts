import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import path from "node:path";
import sharp from "sharp";
import { describe, expect, it } from "vitest";
import { getLayout, LAYOUT_FAMILIES } from "../layouts";
import { getPlate, PLATES, plateUrl } from "./index";

const PUBLIC_PLATES = path.resolve(import.meta.dirname, "../../../../public/plates");
const allFiles = () => PLATES.flatMap((p) => Object.values(p.files).filter((f): f is NonNullable<typeof f> => Boolean(f)));

describe("plates", () => {
  it("has all fourteen flavors and twenty-three plate files", () => {
    expect(PLATES).toHaveLength(14);
    const perBrand = (b: string) => PLATES.filter((p) => p.brand === b).length;
    expect({ VELO: perBrand("VELO"), LOKA: perBrand("LOKA"), TEYA: perBrand("TEYA") }).toEqual({ VELO: 4, LOKA: 5, TEYA: 5 });
    expect(allFiles()).toHaveLength(23);
    for (const p of PLATES) {
      expect(LAYOUT_FAMILIES, p.flavor_code).toContain(p.layout_family);
      expect(p.status).toBe("MOCK");
      const kind = getLayout(p.layout_family)!.geometry.kind;
      expect(Object.keys(p.files).sort(), `${p.brand}/${p.flavor_code}`).toEqual(kind === "dual" ? ["back", "front"] : ["wrap"]);
    }
  });

  it("matches every file on disk to its manifest record", async () => {
    for (const f of allFiles()) {
      const bytes = readFileSync(path.join(PUBLIC_PLATES, f.path));
      expect(createHash("sha256").update(bytes).digest("hex"), f.path).toBe(f.sha256);
      const meta = await sharp(bytes).metadata();
      expect({ w: meta.width, h: meta.height, format: meta.format }, f.path).toEqual({ w: f.width, h: f.height, format: "webp" });
      expect(f.source_sha256, f.path).toMatch(/^[0-9a-f]{64}$/);
    }
  });

  it("has the aspect ratio of its layout geometry", () => {
    for (const p of PLATES) {
      const geometry = getLayout(p.layout_family)!.geometry;
      for (const f of Object.values(p.files)) {
        if (!f) continue;
        if (geometry.kind === "dual") expect(f.width / f.height, f.path).toBeCloseTo(0.75, 2);
        else expect(Math.abs(f.width / f.height - 21 / 9), f.path).toBeLessThan(0.01);
      }
    }
  });

  it("finds a plate and builds its url", () => {
    expect(getPlate("TEYA", "LYCHEE")?.files.wrap).toBeDefined();
    expect(getPlate("LOKA", "NOPE")).toBeUndefined();
    expect(plateUrl(getPlate("LOKA", "ORIGINAL")!.files.front!)).toBe("/plates/loka/original_front.webp");
  });
});
