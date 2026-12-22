import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { getLayout, LAYOUT_FAMILIES } from "./index";

const MAPS = path.resolve(import.meta.dirname, "../../../../../docs/domain/packaging-coordinate-maps.md");

interface MapRow { id: string; x: number; y: number; w: number; h: number }

/** Reads the slot rows of each `## n. Brand — `FAMILY`` section of the coordinate maps. */
function parseMaps(): Record<string, MapRow[]> {
  const out: Record<string, MapRow[]> = {};
  let family: string | null = null;
  for (const line of readFileSync(MAPS, "utf-8").split(/\r?\n/)) {
    const heading = /^## \d+\..*`([A-Z0-9_]+)`/.exec(line);
    if (heading) {
      family = heading[1];
      out[family] = [];
      continue;
    }
    const cells = line.split("|").map((c) => c.trim());
    const id = /^`([a-z_]+)`$/.exec(cells[2] ?? "")?.[1];
    const box = /^`([\d.]+)%, ([\d.]+)%, ([\d.]+)%, ([\d.]+)%`$/.exec(cells[3] ?? "");
    if (family && id && box) out[family].push({ id, x: Number(box[1]), y: Number(box[2]), w: Number(box[3]), h: Number(box[4]) });
  }
  return out;
}

describe("layouts", () => {
  it("pins every slot to the coordinate maps", () => {
    const maps = parseMaps();
    expect(Object.keys(maps).sort()).toEqual([...LAYOUT_FAMILIES].sort());
    for (const family of LAYOUT_FAMILIES) {
      const layout = getLayout(family);
      expect(layout, family).toBeDefined();
      const expected = maps[family];
      expect(expected.length, family).toBeGreaterThan(0);
      expect(layout!.slots.map((s) => s.id), family).toEqual(expected.map((r) => r.id));
      for (const row of expected) {
        const slot = layout!.slots.find((s) => s.id === row.id)!;
        expect({ x: slot.x, y: slot.y, w: slot.w, h: slot.h }, `${family}/${row.id}`).toEqual({ x: row.x, y: row.y, w: row.w, h: row.h });
      }
    }
  });

  it("knows three families with their geometry", () => {
    expect([...LAYOUT_FAMILIES]).toEqual(["POP_ART_POUCH_V1", "BATIK_WHITE_GROUND_V1", "WRAP_LABEL_PET_V1"]);
    expect(getLayout("POP_ART_POUCH_V1")).toMatchObject({ brand: "VELO", version: 1, geometry: { kind: "dual", aspect: "3:4" } });
    expect(getLayout("BATIK_WHITE_GROUND_V1")).toMatchObject({ brand: "LOKA", version: 1, geometry: { kind: "dual", aspect: "3:4" } });
    expect(getLayout("WRAP_LABEL_PET_V1")).toMatchObject({ brand: "TEYA", version: 1, geometry: { kind: "wrap", aspect: "21:9" } });
    expect(getLayout("NOPE")).toBeUndefined();
  });

  it("marks exactly the domestic-only slots", () => {
    const flagged = LAYOUT_FAMILIES.flatMap((f) => getLayout(f)!.slots.filter((s) => s.domesticOnly).map((s) => s.id));
    expect([...new Set(flagged)].sort()).toEqual(["front_bpom_md", "wrap_bpom_qr", "wrap_front_bpom_md"]);
  });

  it("never repeats the BPOM number on the back of a dual layout", () => {
    for (const family of ["POP_ART_POUCH_V1", "BATIK_WHITE_GROUND_V1"]) {
      const backBpom = getLayout(family)!.slots.filter((s) => s.panel === "back" && s.bind === "bpom_md");
      expect(backBpom, family).toEqual([]);
    }
  });

  it("keeps every slot inside its panel", () => {
    for (const family of LAYOUT_FAMILIES) {
      for (const s of getLayout(family)!.slots) {
        expect(s.x + s.w, `${family}/${s.id} width`).toBeLessThanOrEqual(100);
        expect(s.y + s.h, `${family}/${s.id} height`).toBeLessThanOrEqual(100);
      }
    }
  });

  it("uses the right panel for each slot prefix", () => {
    for (const family of LAYOUT_FAMILIES) {
      for (const s of getLayout(family)!.slots) {
        const expected = s.id.startsWith("front_") ? "front" : s.id.startsWith("back_") ? "back" : "wrap";
        expect(s.panel, `${family}/${s.id}`).toBe(expected);
      }
    }
  });

  it("backs the Loka marks that sit over the batik with white, because the plate has no white zone there", () => {
    const backed = getLayout("BATIK_WHITE_GROUND_V1")!.slots.filter((s) => s.backing === "white").map((s) => s.id);
    expect(backed.sort()).toEqual(["back_scan_strip", "front_bpom_md", "front_halal_badge"]);
    for (const family of ["POP_ART_POUCH_V1", "WRAP_LABEL_PET_V1"]) {
      expect(getLayout(family)!.slots.some((s) => s.backing), family).toBe(false);
    }
  });
});
