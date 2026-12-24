import { describe, expect, it } from "vitest";
import { getAppTheme } from "./theme";

describe("app theme", () => {
  it("uses the brand navy with a gold accent kept apart from the warning colour", () => {
    const t = getAppTheme("light");
    expect(t.palette.primary.main).toBe("#0f2547");
    expect(t.palette.secondary.main).toBe("#e5a52d");
    expect(t.palette.warning.main).not.toBe(t.palette.secondary.main);
    expect(t.palette.background.default).toBe("#f7f8fa");
  });

  it("has its own dark values", () => {
    const t = getAppTheme("dark");
    expect(t.palette.primary.main).toBe("#9dbcf0");
    expect(t.palette.background.paper).toBe("#151e2e");
  });

  it("writes buttons in sentence case and draws cards with a border, not a shadow", () => {
    const t = getAppTheme("light");
    expect(t.typography.button.textTransform).toBe("none");
    expect(t.components?.MuiPaper?.defaultProps?.elevation).toBeUndefined();
    expect(t.components?.MuiCard?.defaultProps?.variant).toBe("outlined");
  });
});
