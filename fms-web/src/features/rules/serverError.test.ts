import { describe, expect, it } from "vitest";
import { mapServerError } from "./serverError";

describe("mapServerError", () => {
  it("puts a message on the field it quotes", () => {
    expect(mapServerError("profile param 'q10' must not exceed 10", ["q10", "refTempC"])).toEqual({
      field: "q10",
      message: "profile param 'q10' must not exceed 10",
    });
  });

  it("leaves a message with no known key for the form", () => {
    expect(mapServerError("No active profile for BRINE", ["saltMassKg"])).toEqual({ field: null, message: "No active profile for BRINE" });
    expect(mapServerError("profile param 'other' bad", ["q10"])).toEqual({ field: null, message: "profile param 'other' bad" });
  });
});
