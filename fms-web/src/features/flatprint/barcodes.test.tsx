import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import Ean13Bars from "./Ean13Bars";
import QrMatrix from "./QrMatrix";

describe("Ean13Bars", () => {
  it("draws the bars and the digits as vector paths", () => {
    render(<Ean13Bars digits="8991234567891" />);
    const box = screen.getByTestId("ean13-svg");
    expect(box.querySelector("svg")).not.toBeNull();
    expect(box.querySelectorAll("svg path").length).toBeGreaterThan(0);
    expect(box).toHaveAttribute("aria-label", "EAN-13 8991234567891");
    expect(box.querySelector("img, canvas")).toBeNull();
  });

  it("renders nothing for an empty value", () => {
    const { container } = render(<Ean13Bars digits="" />);
    expect(container).toBeEmptyDOMElement();
  });
});

describe("QrMatrix", () => {
  it("draws a QR as a vector", () => {
    render(<QrMatrix payload="https://example.test/x" />);
    const box = screen.getByTestId("qr-svg");
    expect(box.querySelectorAll("svg path").length).toBeGreaterThan(0);
    expect(box.querySelector("img, canvas")).toBeNull();
  });

  it("does not create a script element from a hostile payload", () => {
    const { container } = render(<QrMatrix payload={'<script>alert(1)</script><img src=x onerror=alert(1)>'} />);
    expect(screen.getByTestId("qr-svg").querySelector("svg")).not.toBeNull();
    expect(container.querySelector("script")).toBeNull();
    expect(container.querySelector("img")).toBeNull();
    expect(container.innerHTML).not.toMatch(/onerror/i);
  });

  it("renders nothing for an empty payload", () => {
    const { container } = render(<QrMatrix payload="" />);
    expect(container).toBeEmptyDOMElement();
  });
});
