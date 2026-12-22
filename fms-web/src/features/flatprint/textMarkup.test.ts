import { describe, expect, it } from "vitest";
import { segmentMarkup } from "./textMarkup";

describe("segmentMarkup", () => {
  it("marks **text** as bold", () => {
    expect(segmentMarkup("Cassava, **Coconut**, salt")).toEqual([
      { text: "Cassava, ", bold: false },
      { text: "Coconut", bold: true },
      { text: ", salt", bold: false },
    ]);
  });

  it("keeps an unmatched marker as literal text", () => {
    expect(segmentMarkup("a **b")).toEqual([{ text: "a **b", bold: false }]);
  });

  it("does not parse html", () => {
    expect(segmentMarkup("<b>x</b>")).toEqual([{ text: "<b>x</b>", bold: false }]);
  });

  it("handles several markers and an empty string", () => {
    expect(segmentMarkup("**a** and **b**")).toEqual([
      { text: "a", bold: true },
      { text: " and ", bold: false },
      { text: "b", bold: true },
    ]);
    expect(segmentMarkup("")).toEqual([]);
  });
});
