import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { RuleForm } from "./RuleForm";
import type { InputField, ParamField } from "./types";

const brine: InputField[] = [
  { key: "saltMassKg", type: "NUMBER", required: true, fields: [] },
  { key: "waterMassKg", type: "NUMBER", required: true, fields: [] },
  { key: "productWaterMassKg", type: "NUMBER", required: false, fields: [] },
  { key: "nitritePpm", type: "NUMBER", required: false, fields: [] },
];
const thermal: InputField[] = [
  {
    key: "readings", type: "GROUP", required: true, fields: [
      { key: "at", type: "DATETIME", required: true, fields: [] },
      { key: "tempC", type: "NUMBER", required: true, fields: [] },
    ],
  },
];
const q10: ParamField[] = [
  { key: "q10", type: "NUMBER", required: true, bound: "POSITIVE", max: 10, wholeNumber: false },
  { key: "staleAfterMinutes", type: "NUMBER", required: false, bound: "POSITIVE", max: null, wholeNumber: true },
];

const changeover: ParamField[] = [
  { key: "incompatible", type: "PAIR_LIST", required: true, bound: "NONE", max: null, wholeNumber: false },
  { key: "wetCleanRequiredTags", type: "LIST", required: false, bound: "NONE", max: null, wholeNumber: false },
];

const onSubmit = vi.fn();

describe("RuleForm", () => {
  beforeEach(() => {
    onSubmit.mockReset().mockResolvedValue({});
  });

  it("sends only filled fields, as numbers", async () => {
    render(<RuleForm fields={brine} onSubmit={onSubmit} />);
    await userEvent.type(screen.getByLabelText(/Salt mass kg/), "2");
    await userEvent.type(screen.getByLabelText(/^Water mass kg/), "98");
    await userEvent.click(screen.getByRole("button", { name: "Run check" }));
    expect(onSubmit).toHaveBeenCalledWith({ saltMassKg: 2, waterMassKg: 98 });
  });

  it("refuses an empty required reading list", async () => {
    render(<RuleForm fields={thermal} onSubmit={onSubmit} />);
    await userEvent.click(screen.getByRole("button", { name: "Remove row 1" }));
    await userEvent.click(screen.getByRole("button", { name: "Run check" }));
    expect(await screen.findByText("Add at least one row")).toBeInTheDocument();
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it("sends reading rows with ISO times and numeric values", async () => {
    render(<RuleForm fields={thermal} onSubmit={onSubmit} />);
    await userEvent.click(screen.getByRole("button", { name: "Add row" }));
    const times = screen.getAllByLabelText(/^At/);
    const temps = screen.getAllByLabelText(/^Temp c/);
    await userEvent.type(times[0], "2026-12-18T08:00");
    await userEvent.type(temps[0], "72.5");
    await userEvent.type(times[1], "2026-12-18T08:05");
    await userEvent.type(temps[1], "73");
    await userEvent.click(screen.getByRole("button", { name: "Run check" }));
    const sent = onSubmit.mock.calls[0][0] as { readings: { at: string; tempC: number }[] };
    expect(sent.readings).toHaveLength(2);
    expect(sent.readings[0].at).toBe(new Date("2026-12-18T08:00").toISOString());
    expect(sent.readings[0].tempC).toBe(72.5);
    expect(sent.readings[1].tempC).toBe(73);
  });

  it("refuses a comma decimal", async () => {
    render(<RuleForm fields={brine} onSubmit={onSubmit} />);
    await userEvent.type(screen.getByLabelText(/Salt mass kg/), "1,5");
    await userEvent.type(screen.getByLabelText(/^Water mass kg/), "98");
    await userEvent.click(screen.getByRole("button", { name: "Run check" }));
    expect(await screen.findByText("Use a dot for decimals")).toBeInTheDocument();
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it("checks max and whole-number params", async () => {
    render(<RuleForm fields={q10} onSubmit={onSubmit} submitLabel="Save" />);
    await userEvent.type(screen.getByLabelText(/^Q10/), "11");
    await userEvent.type(screen.getByLabelText(/Stale after minutes/), "2.5");
    await userEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByText("Must be at most 10")).toBeInTheDocument();
    expect(screen.getByText("Must be a whole number")).toBeInTheDocument();
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it("shows a server error on the field it names", async () => {
    onSubmit.mockRejectedValue({ response: { data: { message: "profile param 'q10' must not exceed 10" } } });
    render(<RuleForm fields={q10} onSubmit={onSubmit} submitLabel="Save" />);
    await userEvent.type(screen.getByLabelText(/^Q10/), "5");
    await userEvent.click(screen.getByRole("button", { name: "Save" }));
    const input = screen.getByLabelText(/^Q10/);
    expect(await screen.findByText("profile param 'q10' must not exceed 10")).toBeInTheDocument();
    expect(input).toHaveAttribute("aria-invalid", "true");
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("shows other server errors above the form", async () => {
    onSubmit.mockRejectedValue({ response: { data: { message: "No active profile for BRINE" } } });
    render(<RuleForm fields={brine} onSubmit={onSubmit} />);
    await userEvent.type(screen.getByLabelText(/Salt mass kg/), "2");
    await userEvent.type(screen.getByLabelText(/^Water mass kg/), "98");
    await userEvent.click(screen.getByRole("button", { name: "Run check" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("No active profile for BRINE");
  });

  it("sends tag pairs as two-item lists", async () => {
    render(<RuleForm fields={changeover} onSubmit={onSubmit} submitLabel="Save" />);
    await userEvent.type(screen.getByLabelText(/^From tag/), "MILK");
    await userEvent.type(screen.getByLabelText(/^To tag/), "NUTS");
    await userEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(onSubmit).toHaveBeenCalledWith({ incompatible: [["MILK", "NUTS"]] });
  });

  it("keeps existing pairs unchanged when saved again", async () => {
    const given = { incompatible: [["MILK", "NUTS"], ["EGG", "X"]], wetCleanRequiredTags: ["MILK", "EGG"] };
    render(<RuleForm fields={changeover} onSubmit={onSubmit} submitLabel="Save" defaultValues={given} />);
    await userEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(onSubmit).toHaveBeenCalledWith(given);
  });

  it("refuses a pair with one side empty", async () => {
    render(<RuleForm fields={changeover} onSubmit={onSubmit} submitLabel="Save" />);
    await userEvent.type(screen.getByLabelText(/^From tag/), "MILK");
    await userEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByText("Required")).toBeInTheDocument();
    expect(onSubmit).not.toHaveBeenCalled();
  });
});
