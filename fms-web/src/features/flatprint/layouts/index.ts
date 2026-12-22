import batik from "./batik_white_ground_v1.json";
import popArt from "./pop_art_pouch_v1.json";
import wrap from "./wrap_label_pet_v1.json";
import type { LayoutConfig } from "../types";

const LAYOUTS: Record<string, LayoutConfig> = {
  POP_ART_POUCH_V1: popArt as LayoutConfig,
  BATIK_WHITE_GROUND_V1: batik as LayoutConfig,
  WRAP_LABEL_PET_V1: wrap as LayoutConfig,
};

export const LAYOUT_FAMILIES: readonly string[] = Object.keys(LAYOUTS);

export function getLayout(family: string): LayoutConfig | undefined {
  return Object.hasOwn(LAYOUTS, family) ? LAYOUTS[family] : undefined;
}
