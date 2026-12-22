import type { Localized } from "./types";

/** Plain-text handling instructions for the handling icon codes. Unknown codes are reported by the renderer. */
export const HANDLING_LABELS: Record<string, Localized> = {
  RESEAL: { id: "Tutup rapat setelah dibuka", en: "Reseal after opening" },
  DRY_PLACE: { id: "Simpan di tempat sejuk dan kering", en: "Store in a cool, dry place" },
  BIN: { id: "Buang sampah pada tempatnya", en: "Dispose of properly" },
  COLD: { id: "Simpan dalam lemari pendingin", en: "Keep chilled" },
  SHAKE: { id: "Kocok sebelum diminum", en: "Shake well before drinking" },
};
