import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Box, Button, Chip, Paper, Stack, TextField, Typography } from "@mui/material";
import { FlagChips } from "../../components/flags/FlagChips";
import { useAuthStore } from "../../store/authStore";
import { marketLabel } from "../packaging/specForm";
import SpecProofPanel from "../packaging/SpecProofPanel";
import { packingApi } from "./api";
import { messageOf, useKeyedWrite } from "./hooks";
import type { Art, Roll } from "./types";

const FIELDS: [string, (a: Art) => string][] = [
  ["Brand", (a) => a.brand], ["Flavor", (a) => a.flavorCode], ["Pack", (a) => a.itemCode],
  ["Market", (a) => marketLabel(a.market)], ["Plant", (a) => a.plantCode], ["Art version", (a) => `v${a.versionNo}`],
];
const describe = (a: Art) => `${a.brand} ${a.flavorCode} · ${a.itemCode} · ${marketLabel(a.market)} v${a.versionNo} · plant ${a.plantCode}`;

function RollLine({ roll, expected }: { roll: Roll; expected: Art[] }) {
  const art = roll.art;
  const match = art && expected.some((e) => e.specVersionId === art.specVersionId && e.plantCode === art.plantCode);
  const wanted = art ? expected.find((e) => e.specId === art.specId) ?? expected[0] : undefined;
  return (
    <Box>
      <Stack direction="row" spacing={1} sx={{ alignItems: "center" }}>
        <Typography variant="body2">{roll.lotNo}: {art ? describe(art) : "no art recorded"}</Typography>
        {!roll.issued && <Chip size="small" color="warning" label="Not issued to the order" />}
      </Stack>
      {art && !match && wanted && FIELDS.filter(([, of]) => of(art) !== of(wanted)).map(([label, of]) => (
        <Typography key={label} variant="body2" color="error">{label}: {of(art)}, expected {of(wanted)}</Typography>
      ))}
    </Box>
  );
}

/** Is the packaging on the line the art the packing order was given? Hidden for a lot that needs no match. */
export default function PackagingMatchCard({ lotId, factoryId, open }: { lotId: string; factoryId: string; open: boolean }) {
  const canCheck = useAuthStore((s) => s.hasPermission("PACK_CHECK"));
  const canSee = useAuthStore((s) => s.hasPermission("PACK_CHECK") || s.hasPermission("QC_VIEW"));
  const canProof = useAuthStore((s) => s.hasPermission("PACKAGING_VIEW"));
  const view = useQuery({ queryKey: ["packaging-match", lotId, factoryId], queryFn: () => packingApi.match.get(lotId, factoryId), enabled: canSee });
  const check = useKeyedWrite((body: Parameters<typeof packingApi.match.check>[1], key) => packingApi.match.check(lotId, body, key));
  const [scanned, setScanned] = useState<string[]>([]);
  const [entry, setEntry] = useState("");

  if (view.isError) return <Alert severity="warning">{messageOf(view.error)}</Alert>;
  if (!view.data?.required) return null;
  const { expected, issued, last } = view.data;

  const add = () => {
    const lotNo = entry.trim();
    if (lotNo) setScanned((list) => (list.includes(lotNo) ? list : [...list, lotNo]));
    setEntry("");
  };

  return (
    <Paper variant="outlined" sx={{ p: 2 }}>
      <Stack spacing={2}>
        <Typography variant="h6">Packaging match</Typography>
        <Box>
          <Typography variant="subtitle2">Expected</Typography>
          {expected.map((a) => <Typography key={`${a.specVersionId}-${a.plantCode}`} variant="body2">{describe(a)}</Typography>)}
        </Box>
        <Box>
          <Typography variant="subtitle2">Rolls issued to the order</Typography>
          {issued.length === 0 && <Typography variant="body2" color="text.secondary">None issued.</Typography>}
          {issued.map((r) => <RollLine key={r.lotNo} roll={r} expected={expected} />)}
        </Box>
        {last && (
          <Box>
            <Typography variant="subtitle2">Last check</Typography>
            {last.stale && <Alert severity="warning" sx={{ mb: 1 }}>Out of date: the line changed after this check. Check again.</Alert>}
            <FlagChips flags={last.flagCodes.split(",").map((code) => ({ code, severity: last.blocking ? "BLOCK" : "INFO" }))} />
            {last.loaded.map((r) => <RollLine key={r.lotNo} roll={r} expected={expected} />)}
          </Box>
        )}
        {canCheck && open && (
          <Stack spacing={1}>
            <TextField size="small" label="Scan a roll" value={entry} onChange={(e) => setEntry(e.target.value)}
              onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); add(); } }} helperText="Press Enter after each lot number" />
            <Stack direction="row" spacing={1} useFlexGap sx={{ flexWrap: "wrap" }}>
              {scanned.map((n) => <Chip key={n} label={n} onDelete={() => setScanned((list) => list.filter((x) => x !== n))} />)}
            </Stack>
            <Button variant="contained" sx={{ alignSelf: "flex-start" }} disabled={scanned.length === 0 || check.isPending}
              onClick={() => check.mutate({ factoryId, packagingLotIds: [], packagingLotNos: scanned } as never)}>
              Check match
            </Button>
            {check.isError && <Alert severity="error">{messageOf(check.error)}</Alert>}
          </Stack>
        )}
        {canProof && expected.map((a) => (
          <SpecProofPanel key={`${a.specVersionId}-${factoryId}`} specId={a.specId} versionNo={a.versionNo} factoryId={factoryId} />
        ))}
      </Stack>
    </Paper>
  );
}
