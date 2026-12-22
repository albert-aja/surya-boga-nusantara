import { describe, expect, it } from "vitest";
import { fitFontSize } from "./fitText";

describe("fitFontSize", () => {
  it("steps down until the text fits", () => {
    expect(fitFontSize({ start: 12, floor: 6, step: 0.5, fits: (s) => s <= 8 })).toEqual({ size: 8, overflow: false });
  });

  it("stops at the floor and reports overflow", () => {
    expect(fitFontSize({ start: 12, floor: 6, step: 0.5, fits: () => false })).toEqual({ size: 6, overflow: true });
  });

  it("keeps the start size when it already fits", () => {
    expect(fitFontSize({ start: 12, floor: 6, step: 0.5, fits: () => true })).toEqual({ size: 12, overflow: false });
  });

  it("does not go below the floor when the step does not divide the range", () => {
    expect(fitFontSize({ start: 10, floor: 6, step: 1.5, fits: () => false })).toEqual({ size: 6, overflow: true });
  });
});
