import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

describe("flatprint.css", () => {
  const css = readFileSync(path.resolve(import.meta.dirname, "flatprint.css"), "utf-8");

  it("has print rules that isolate the preview", () => {
    expect(css).toContain("@media print");
    expect(css).toContain("@page");
    expect(css).toContain(".fp-print-root");
    expect(css).toContain(".fp-no-print");
  });
});
