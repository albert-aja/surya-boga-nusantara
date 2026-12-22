import bwipjs from "bwip-js/browser";
import { useMemo } from "react";

/**
 * EAN-13 as a vector. The caller has already checked the number with `ean13()`.
 * The digits are drawn by bwip-js as paths, so they print as sharply as the bars.
 */
export default function Ean13Bars({ digits }: { digits: string }) {
  const svg = useMemo(() => (digits ? bwipjs.toSVG({ bcid: "ean13", text: digits, scale: 2, includetext: true }) : ""), [digits]);
  if (!svg) return null;
  return (
    <div
      data-testid="ean13-svg"
      role="img"
      aria-label={`EAN-13 ${digits}`}
      className="fp-vector"
      // The only HTML we inject: the SVG string produced by bwip-js from a number that `ean13()` already validated.
      dangerouslySetInnerHTML={{ __html: svg }}
    />
  );
}
