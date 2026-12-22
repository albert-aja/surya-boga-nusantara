import { readFileSync } from "node:fs";
import path from "node:path";
import { afterEach, describe, expect, it, vi } from "vitest";
import { printPreview } from "./print";

describe("flatprint.css", () => {
  const css = readFileSync(path.resolve(import.meta.dirname, "flatprint.css"), "utf-8");

  it("isolates the preview for print only while the page is marked for printing", () => {
    expect(css).toContain("@media print");
    expect(css).toContain("body.fp-printing");
    expect(css).toContain(".fp-print-root");
    expect(css).toContain(".fp-no-print");
    expect(css).toContain("break-inside: avoid");
  });

  it("does not set a page size or hide the page outside of a preview print", () => {
    expect(css).not.toContain("@page");
    expect(css).not.toMatch(/(^|\n)\s*body \* \{/);
  });

  it("keeps the white backings and the plate in print", () => {
    expect(css).toMatch(/print-color-adjust:\s*exact/);
  });
});

describe("printPreview", () => {
  afterEach(() => vi.restoreAllMocks());

  it("marks the page and sets the page size for this print only", () => {
    let during: { marked: boolean; pageRule: string | null } | null = null;
    vi.spyOn(window, "print").mockImplementation(() => {
      during = { marked: document.body.classList.contains("fp-printing"), pageRule: document.getElementById("fp-print-page")?.textContent ?? null };
    });
    printPreview();
    expect(during).toEqual({ marked: true, pageRule: expect.stringContaining("@page") });
    window.dispatchEvent(new Event("afterprint"));
    expect(document.body.classList.contains("fp-printing")).toBe(false);
    expect(document.getElementById("fp-print-page")).toBeNull();
  });
});
