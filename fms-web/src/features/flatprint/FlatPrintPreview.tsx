import { Alert } from "@mui/material";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import "./flatprint.css";
import { getLayout } from "./layouts";
import { getPlate, plateUrl } from "./plates";
import SlotView from "./slots";
import { computeWarnings, isManufacturerSlot, plantMismatch, slotDrawn } from "./slotRules";
import type { FlatPrintPayload, Mode, PreviewWarning } from "./types";

export interface FlatPrintPreviewProps {
  payload: FlatPrintPayload;
  mode: Mode;
  showGuides?: boolean;
  /** The plant the caller says is making the lot. A different plant on the label blocks the manufacturer block. */
  expectedPlantCode?: string;
  onWarnings?: (warnings: PreviewWarning[]) => void;
}

/**
 * Draws the flat print of one pack: the plate image with the slots of its layout family laid over it.
 * Pure: it fetches nothing and decides nothing about the data beyond what it can see on the label.
 */
export default function FlatPrintPreview({ payload, mode, showGuides = false, expectedPlantCode, onWarnings }: FlatPrintPreviewProps) {
  const layout = getLayout(payload.layout_family);
  const plate = getPlate(payload.brand, payload.flavor_code);
  const [overflow, setOverflow] = useState<Record<string, boolean>>({});
  const onOverflow = useCallback(
    (slotId: string, over: boolean) => setOverflow((prev) => (prev[slotId] === over ? prev : { ...prev, [slotId]: over })),
    [],
  );

  const staticWarnings = useMemo(
    () => (layout ? computeWarnings(layout, payload, mode, expectedPlantCode) : []),
    [layout, payload, mode, expectedPlantCode],
  );
  const warningsKey = JSON.stringify([
    ...staticWarnings,
    ...Object.keys(overflow).filter((id) => overflow[id]).map((slotId) => ({ slotId, code: "OVERFLOW" })),
  ]);
  const callback = useRef(onWarnings);
  useEffect(() => {
    callback.current = onWarnings;
  });
  useEffect(() => {
    callback.current?.(JSON.parse(warningsKey) as PreviewWarning[]);
  }, [warningsKey]);

  if (!layout) return <Alert severity="error">Unknown layout family {payload.layout_family}</Alert>;
  const panels = layout.geometry.kind === "dual" ? (["front", "back"] as const) : (["wrap"] as const);
  if (!plate || panels.some((panel) => !plate.files[panel])) {
    return <Alert severity="error">No plate for {payload.brand} {payload.flavor_code}</Alert>;
  }

  const mismatch = plantMismatch(payload, expectedPlantCode);
  const scale = layout.geometry.kind === "wrap" ? 0.55 : 1;
  return (
    <div className="fp-root fp-print-root" data-mode={mode} data-kind={layout.geometry.kind}>
      {mismatch && (
        <div role="alert" className="fp-banner">
          {`Plant mismatch: expected ${expectedPlantCode}, the label has ${payload["1_plant"].plant_code}. The manufacturer block is not drawn.`}
        </div>
      )}
      {panels.map((panel) => (
        <div key={panel} className="fp-panel" data-panel={panel} style={{ aspectRatio: layout.geometry.aspect === "3:4" ? "3 / 4" : "21 / 9" }}>
          <img className="fp-plate" src={plateUrl(plate.files[panel]!)} alt="" />
          {layout.slots
            .filter((s) => s.panel === panel && slotDrawn(s, payload) && !(mismatch && isManufacturerSlot(s)))
            .map((s) => (
              <SlotView key={s.id} slot={s} payload={payload} mode={mode} scale={scale} showGuides={showGuides} onOverflow={onOverflow} />
            ))}
          {payload.spec_status !== "ACTIVE" && <div className="fp-mark fp-mark-draft">DRAFT — NOT FOR PRESS</div>}
          {payload.sample && <div className="fp-mark fp-mark-sample">SAMPLE DATA</div>}
        </div>
      ))}
    </div>
  );
}
