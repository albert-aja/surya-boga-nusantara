import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import FlatPrintLab from "./FlatPrintLab";

const slot = (container: HTMLElement, id: string) => container.querySelector(`[data-slot-id="${id}"]`) as HTMLElement | null;

async function choose(label: string, option: string) {
  await userEvent.click(screen.getByRole("combobox", { name: label }));
  await userEvent.click(await screen.findByRole("option", { name: option }));
}

afterEach(() => vi.restoreAllMocks());

describe("FlatPrintLab", () => {
  it("starts with Loka Original, Domestic, proof mode and no warnings", () => {
    const { container } = render(<FlatPrintLab />);
    expect(container.querySelectorAll(".fp-panel")).toHaveLength(2);
    expect(within(slot(container, "back_inkjet_box")!).getByText(/KODE PRODUKSI/)).toBeInTheDocument();
    expect(screen.getByText("No warnings")).toBeInTheDocument();
  });

  it("switches to the Teya wrap when the brand changes", async () => {
    const { container } = render(<FlatPrintLab />);
    await choose("Brand", "Teya");
    expect(container.querySelectorAll(".fp-panel")).toHaveLength(1);
    expect(slot(container, "wrap_front_net_vol")).not.toBeNull();
  });

  it("updates the net weight when the size changes", async () => {
    const { container } = render(<FlatPrintLab />);
    await choose("Size", "60 g");
    expect(within(slot(container, "front_net_wt")!).getByText("60 g")).toBeInTheDocument();
  });

  it("drops the domestic marks when the market is Export", async () => {
    const { container } = render(<FlatPrintLab />);
    expect(slot(container, "front_bpom_md")).not.toBeNull();
    await choose("Market", "Export (SG)");
    expect(slot(container, "front_bpom_md")).toBeNull();
    expect(screen.queryByText(/BPOM RI MD/)).not.toBeInTheDocument();
  });

  it("empties the inkjet window in press mode", async () => {
    const { container } = render(<FlatPrintLab />);
    await choose("Mode", "Press");
    expect(slot(container, "back_inkjet_box")).toBeEmptyDOMElement();
  });

  it("shows slot ids when guides are on", async () => {
    render(<FlatPrintLab />);
    expect(screen.queryByText("back_scan_strip")).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole("switch", { name: "Slot guides" }));
    expect(screen.getByText("back_scan_strip")).toBeInTheDocument();
  });

  it("prints only the previews, through the browser", async () => {
    let marked = false;
    const print = vi.spyOn(window, "print").mockImplementation(() => {
      marked = document.body.classList.contains("fp-printing");
    });
    render(<FlatPrintLab />);
    await userEvent.click(screen.getByRole("button", { name: "Print" }));
    expect(print).toHaveBeenCalledTimes(1);
    expect(marked).toBe(true);
    window.dispatchEvent(new Event("afterprint"));
    expect(document.body.classList.contains("fp-printing")).toBe(false);
  });
});
