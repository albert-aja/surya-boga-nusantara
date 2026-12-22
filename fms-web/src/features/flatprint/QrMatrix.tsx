import bwipjs from "bwip-js/browser";
import { useMemo } from "react";

/**
 * A QR code as a vector. The caller limits the payload length (`QR_MAX_CHARS`).
 * bwip-js writes only path data into the SVG, never the payload text.
 */
type QrOptions = Parameters<typeof bwipjs.toSVG>[0] & { eclevel: "L" | "M" | "Q" | "H" };

export default function QrMatrix({ payload }: { payload: string }) {
  const svg = useMemo(() => {
    // `eclevel` is a BWIPP option the bwip-js typings do not list.
    const options: QrOptions = { bcid: "qrcode", text: payload, eclevel: "M" };
    return payload ? bwipjs.toSVG(options) : "";
  }, [payload]);
  if (!svg) return null;
  return (
    <div
      data-testid="qr-svg"
      role="img"
      aria-label="QR code"
      className="fp-vector"
      // The only HTML we inject: the SVG string produced by bwip-js, which contains paths only.
      dangerouslySetInnerHTML={{ __html: svg }}
    />
  );
}
