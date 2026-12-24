import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Box, Button, FormControlLabel, MenuItem, Stack, Switch, TextField, ToggleButton, ToggleButtonGroup, Typography } from "@mui/material";
import FlatPrintPreview from "../flatprint/FlatPrintPreview";
import { printPreview } from "../flatprint/print";
import type { Mode, PreviewWarning } from "../flatprint/types";
import { orgApi } from "../org/api";
import { useProfiles, useProof } from "./hooks";

const messageOf = (e: unknown) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? "The proof could not be loaded";

/** The pack proof of one saved spec version, for one plant. It draws only what the server returns. */
/** With {@code factoryId} the plant is fixed (a released work order) and the panel opens in press mode. */
export default function SpecProofPanel({ specId, versionNo, factoryId }: { specId: string; versionNo: number; factoryId?: string }) {
  const profiles = useProfiles();
  const factories = useQuery({ queryKey: ["factories"], queryFn: orgApi.factories });
  const [picked, setPicked] = useState("");
  const [mode, setMode] = useState<Mode>(factoryId ? "press" : "proof");
  const [guides, setGuides] = useState(false);
  const [warnings, setWarnings] = useState<PreviewWarning[]>([]);

  const plants = (profiles.data ?? []).filter((p) => p.status === "ACTIVE");
  const plant = factoryId ? plants.find((p) => p.factoryId === factoryId) : plants.find((p) => p.factoryId === picked) ?? plants[0];
  const proof = useProof(specId, versionNo, { factoryId: plant?.factoryId });
  // A refetch that fails keeps the old data in the cache: draw nothing then.
  const payload = proof.isError ? undefined : proof.data;
  const factoryName = (id: string) => factories.data?.find((f) => f.id === id)?.name ?? "";

  if (profiles.data && !plant) return <Alert severity="info">{factoryId ? "You cannot see an active print profile for that plant." : "No active plant print profile yet."}</Alert>;
  if (profiles.isError) return <Alert severity="warning">Could not load the plant print profiles.</Alert>;

  return (
    <Box>
      <Stack direction="row" spacing={2} useFlexGap sx={{ flexWrap: "wrap", alignItems: "center", mb: 2 }}>
        {!factoryId && (
          <TextField select size="small" label="Plant" value={plant?.factoryId ?? ""} onChange={(e) => setPicked(e.target.value)} sx={{ minWidth: 220 }}>
            {plants.map((p) => <MenuItem key={p.id} value={p.factoryId}>{p.plantCode} – {factoryName(p.factoryId)}</MenuItem>)}
          </TextField>
        )}
        <ToggleButtonGroup size="small" exclusive value={mode} onChange={(_e, m: Mode | null) => m && setMode(m)}>
          <ToggleButton value="proof">Proof</ToggleButton>
          <ToggleButton value="press">Press</ToggleButton>
        </ToggleButtonGroup>
        <FormControlLabel control={<Switch checked={guides} onChange={(e) => setGuides(e.target.checked)} />} label="Slot guides" />
        <Button variant="outlined" disabled={!payload} onClick={printPreview}>Print</Button>
      </Stack>
      {proof.isError && <Alert severity="error">{messageOf(proof.error)}</Alert>}
      {!payload && !proof.isError && <Typography color="text.secondary">Loading proof…</Typography>}
      {payload && (
        <>
          {payload.spec_status === "DRAFT" && <Alert severity="warning" sx={{ mb: 1 }}>Draft — not for press.</Alert>}
          {payload.sample && <Alert severity="warning" sx={{ mb: 1 }}>Sample data — not real regulatory values.</Alert>}
          {warnings.length > 0 && (
            <Alert severity="info" sx={{ mb: 1 }}>
              {warnings.map((w) => <div key={`${w.slotId}-${w.code}`}>{w.code} ({w.slotId}){w.detail ? `: ${w.detail}` : ""}</div>)}
            </Alert>
          )}
          <FlatPrintPreview payload={payload} mode={mode} showGuides={guides} expectedPlantCode={plant?.plantCode} onWarnings={setWarnings} />
        </>
      )}
    </Box>
  );
}
