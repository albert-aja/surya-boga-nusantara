import type { Brand } from "../types";
import manifest from "./plates.manifest.json";

export interface PlateFile {
  /** Path under `/plates`. */
  path: string;
  width: number;
  height: number;
  /** Hash of the committed webp, checked by a test. */
  sha256: string;
  /** Hash of the source image the webp was made from. */
  source_sha256: string;
}

export interface PlateEntry {
  brand: Brand;
  flavor_code: string;
  layout_family: string;
  /** MOCK until real press art replaces the plate. */
  status: "MOCK" | "FINAL";
  files: { front?: PlateFile; back?: PlateFile; wrap?: PlateFile };
}

export const PLATES: readonly PlateEntry[] = (manifest as unknown as { plates: PlateEntry[] }).plates;

export function getPlate(brand: Brand, flavorCode: string): PlateEntry | undefined {
  return PLATES.find((p) => p.brand === brand && p.flavor_code === flavorCode);
}

export function plateUrl(file: PlateFile): string {
  return `/plates/${file.path}`;
}
