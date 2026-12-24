import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Link as RouterLink } from "react-router-dom";
import { Alert, Box, Button, Dialog, DialogActions, DialogContent, DialogTitle, Link, MenuItem, Stack, TextField, Typography } from "@mui/material";
import { useAuthStore } from "../../store/authStore";
import { orgApi } from "../org/api";
import { useLotArt, useProfiles, useRecordArt } from "./hooks";
import { marketLabel } from "./specForm";
import { specStatusLabel } from "./statusColor";
import type { LotArtView } from "./types";

const messageOf = (e: unknown) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? "The printed art could not be loaded";

/** Which art is printed on a packaging lot. QA records it for supplier-printed packaging. */
export default function LotArtSection({ lotId }: { lotId: string }) {
  const canView = useAuthStore((s) => s.hasPermission("PACKAGING_VIEW"));
  const canRecord = useAuthStore((s) => s.hasPermission("QA_RELEASE"));
  const view = useLotArt(lotId, canView);
  const [recording, setRecording] = useState(false);

  if (!canView) return null;
  // The lot page is open to every plant, the art record only to the plant that keeps it.
  if (view.isError) {
    const hidden = (view.error as { response?: { status?: number } } | null)?.response?.status === 404;
    return <Alert severity={hidden ? "info" : "warning"} sx={{ mb: 2 }}>{hidden ? "The art of this lot is kept by another plant." : messageOf(view.error)}</Alert>;
  }
  if (!view.data?.applicable) return null;
  const { art, choices } = view.data;
  const inHouse = art?.source === "CONVERSION";

  return (
    <Box sx={{ mb: 2 }}>
      <Typography variant="h6">Printed art</Typography>
      {art ? (
        <Stack direction="row" spacing={2} sx={{ alignItems: "center", flexWrap: "wrap" }}>
          <Typography>
            {marketLabel(art.market)} v{art.versionNo}, printed for {art.plantCode} ({inHouse ? "printed in-house" : "recorded by QA"}){art.sample ? " · sample data" : ""}
          </Typography>
          <Link component={RouterLink} to={`/packaging/specs/${art.specId}`}>Open spec</Link>
          {art.woId && <Link component={RouterLink} to={`/work-orders/${art.woId}`}>Print run</Link>}
        </Stack>
      ) : (
        <Typography color="text.secondary">No art recorded for this lot.</Typography>
      )}
      {canRecord && !inHouse && (
        <Button size="small" variant="outlined" sx={{ mt: 1 }} onClick={() => setRecording(true)}>{art ? "Correct art" : "Record art"}</Button>
      )}
      {recording && <RecordDialog lotId={lotId} choices={choices} onClose={() => setRecording(false)} />}
    </Box>
  );
}

function RecordDialog({ lotId, choices, onClose }: { lotId: string; choices: LotArtView["choices"]; onClose: () => void }) {
  const profiles = useProfiles();
  const factories = useQuery({ queryKey: ["factories"], queryFn: orgApi.factories });
  const record = useRecordArt(lotId);
  const [specVersionId, setVersion] = useState("");
  const [printedForFactoryId, setFactory] = useState("");
  const plants = (profiles.data ?? []).filter((p) => p.status === "ACTIVE");
  const name = (id: string) => factories.data?.find((f) => f.id === id)?.name ?? "";

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>Art printed on this lot</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          {record.isError && <Alert severity="error">{messageOf(record.error)}</Alert>}
          {choices.length === 0 && <Alert severity="info">No approved spec names this packaging item yet.</Alert>}
          <TextField select size="small" label="Art version" value={specVersionId} onChange={(e) => setVersion(e.target.value)}>
            {choices.map((c) => (
              <MenuItem key={c.specVersionId} value={c.specVersionId}>{marketLabel(c.market)} v{c.versionNo} ({specStatusLabel(c.status)})</MenuItem>
            ))}
          </TextField>
          <TextField select size="small" label="Printed for plant" value={printedForFactoryId} onChange={(e) => setFactory(e.target.value)}>
            {plants.map((p) => <MenuItem key={p.id} value={p.factoryId}>{p.plantCode} – {name(p.factoryId)}</MenuItem>)}
          </TextField>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Back</Button>
        <Button variant="contained" disabled={!specVersionId || !printedForFactoryId || record.isPending}
          onClick={() => record.mutate({ specVersionId, printedForFactoryId }, { onSuccess: onClose })}>
          Save
        </Button>
      </DialogActions>
    </Dialog>
  );
}
