/**
 * Finds the largest font size, from `start` down to `floor` in steps of `step`, at which the text fits.
 * Pure: the caller supplies `fits`, which measures the real element in the browser.
 */
export function fitFontSize(o: { start: number; floor: number; step: number; fits: (size: number) => boolean }): {
  size: number;
  overflow: boolean;
} {
  let size = o.start;
  while (size > o.floor && !o.fits(size)) size = Math.max(o.floor, size - o.step);
  return { size, overflow: !o.fits(size) };
}
