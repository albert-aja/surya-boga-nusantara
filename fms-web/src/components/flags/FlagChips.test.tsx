import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { FlagChips, RuleResultCard } from "./FlagChips";
import { flagLabel } from "./flagLabels";

describe("FlagChips", () => {
  it("shows the label for a known code and the raw code for an unknown one", () => {
    render(<FlagChips flags={[{ code: "UNDER_SALTED_SPOILAGE_RISK", severity: "BLOCK" }, { code: "SOMETHING_NEW", severity: "INFO" }]} />);
    expect(screen.getByText(flagLabel("UNDER_SALTED_SPOILAGE_RISK"))).toBeInTheDocument();
    expect(flagLabel("UNDER_SALTED_SPOILAGE_RISK")).not.toBe("UNDER_SALTED_SPOILAGE_RISK");
    expect(screen.getByText("SOMETHING_NEW")).toBeInTheDocument();
  });

  it("renders an unknown severity with a default chip", () => {
    render(<FlagChips flags={[{ code: "X_FLAG", severity: "WEIRD" }]} />);
    const chip = screen.getByText("X_FLAG").closest(".MuiChip-root");
    expect(chip).toHaveClass("MuiChip-colorDefault");
  });

  it("names a blocking flag as blocking", () => {
    render(<FlagChips flags={[{ code: "UNDER_SALTED_SPOILAGE_RISK", severity: "BLOCK" }]} />);
    expect(screen.getByLabelText(`${flagLabel("UNDER_SALTED_SPOILAGE_RISK")} (blocks)`)).toBeInTheDocument();
  });

  it("says when there are no flags", () => {
    render(<FlagChips flags={[]} />);
    expect(screen.getByText("No flags")).toBeInTheDocument();
  });
});

describe("RuleResultCard", () => {
  const base = { traceId: "t1", metrics: { saltPct: 2.345678, brineStrength: "LOW" }, flags: [] };

  it("warns when the result blocks", () => {
    render(<RuleResultCard result={{ ...base, blocking: true, flags: [{ code: "UNDER_SALTED_SPOILAGE_RISK", severity: "BLOCK" }] }} />);
    expect(screen.getByRole("alert")).toHaveTextContent("This result blocks the step");
  });

  it("has no alert when it does not block", () => {
    render(<RuleResultCard result={{ ...base, blocking: false }} />);
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("shows every metric as given", () => {
    render(<RuleResultCard result={{ ...base, blocking: false }} />);
    expect(screen.getByText("saltPct")).toBeInTheDocument();
    expect(screen.getByText("2.345678")).toBeInTheDocument();
    expect(screen.getByText("LOW")).toBeInTheDocument();
  });
});
