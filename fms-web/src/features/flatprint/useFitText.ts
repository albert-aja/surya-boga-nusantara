import { useLayoutEffect, useState, type RefObject } from "react";
import { fitFontSize } from "./fitText";

/**
 * Shrinks the font of a fixed-size box until its text fits, down to a floor, and reports whether it still overflows.
 * Sizes are in `cqw` (container width units), so the text scales with the plate. Re-measures when `deps` change.
 */
export function useFitText(
  ref: RefObject<HTMLElement | null>,
  o: { start: number; floor: number; step: number; deps: readonly unknown[] },
): { size: number; overflow: boolean } {
  const [result, setResult] = useState({ size: o.start, overflow: false });
  const depKey = JSON.stringify(o.deps);

  useLayoutEffect(() => {
    const el = ref.current;
    if (!el) return;
    const fits = (size: number) => {
      el.style.fontSize = `${size}cqw`;
      return el.scrollHeight <= el.clientHeight && el.scrollWidth <= el.clientWidth;
    };
    const next = fitFontSize({ start: o.start, floor: o.floor, step: o.step, fits });
    el.style.fontSize = `${next.size}cqw`;
    setResult((prev) => (prev.size === next.size && prev.overflow === next.overflow ? prev : next));
  }, [ref, o.start, o.floor, o.step, depKey]);

  return result;
}
