import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { render, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import FlatPrintPreview from "../flatprint/FlatPrintPreview";
import { getLayout } from "../flatprint/layouts";
import type { PreviewWarning } from "../flatprint/types";
import type { ProofPayload } from "./types";

// The same file the backend tests compare their payload against: a rename on either side fails one of them.
const proof = JSON.parse(readFileSync(resolve(import.meta.dirname, "../../../../docs/domain/flatprint-proof.example.json"), "utf8")) as ProofPayload;

describe("proof contract", () => {
  it("has the top-level keys of the web payload", () => {
    expect(Object.keys(proof)).toEqual(["spec_status", "sample", "brand", "layout_family", "flavor_code", "market", "gtin", "1_plant",
      "2_flavor_recipe", "3_pack_size", "4_market_region", "5_live_overprint", "proof_meta"]);
    expect(Object.keys(proof.proof_meta)).toEqual(["spec_id", "version_no", "plant_factory_id", "content_hash", "generated_at"]);
    expect(getLayout(proof.layout_family)).toBeDefined();
  });

  it("is drawn by the renderer", async () => {
    const warnings = vi.fn();
    const view = render(<FlatPrintPreview payload={proof} mode="proof" onWarnings={warnings} />);
    expect(view.container.querySelectorAll("img.fp-plate").length).toBeGreaterThan(0);
    await waitFor(() => expect(warnings).toHaveBeenCalled());
    const codes = (warnings.mock.calls.at(-1)![0] as PreviewWarning[]).map((w) => w.code);
    expect(codes).not.toContain("PLANT_CODE_MISMATCH");
    expect(codes).not.toContain("GTIN_NOT_EAN13");
    expect(codes).not.toContain("OVERFLOW");
  });
});
