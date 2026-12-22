export interface TextSegment {
  text: string;
  bold: boolean;
}

/** Splits text on `**bold**` markers. An unmatched marker stays as plain text; nothing is parsed as HTML. */
export function segmentMarkup(text: string): TextSegment[] {
  const out: TextSegment[] = [];
  let rest = text;
  while (rest.length > 0) {
    const open = rest.indexOf("**");
    const close = open >= 0 ? rest.indexOf("**", open + 2) : -1;
    if (open < 0 || close < 0) {
      out.push({ text: rest, bold: false });
      break;
    }
    if (open > 0) out.push({ text: rest.slice(0, open), bold: false });
    out.push({ text: rest.slice(open + 2, close), bold: true });
    rest = rest.slice(close + 2);
  }
  return out;
}
