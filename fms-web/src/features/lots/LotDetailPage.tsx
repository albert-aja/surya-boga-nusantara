import PackReleaseTab from "../packing/PackReleaseTab";
import { useAuthStore } from "../../store/authStore";
import LotArtSection from "../packaging/LotArtSection";
import { useState } from "react";
import { useParams } from "react-router-dom";
import { Alert, Box, Chip, Paper, Stack, Tab, Tabs, Typography } from "@mui/material";
import { FlagChips } from "../../components/flags/FlagChips";
import LotChecksTab from "./LotChecksTab";
import LotHoldsTab from "./LotHoldsTab";
import LotTraceTab from "./LotTraceTab";
import { useLot } from "./hooks";
import { lotStatusColor } from "./statusColor";

const day = (iso: string | null) => (iso ? iso.slice(0, 10) : "—");

export default function LotDetailPage() {
  const { id = "" } = useParams();
  const lot = useLot(id);
  const [tab, setTab] = useState<"checks" | "holds" | "trace" | "pack">("checks");
  const canPack = useAuthStore((s) => s.hasPermission("PACK_CHECK") || s.hasPermission("QA_RELEASE"));

  if (lot.isLoading) return null;
  if (lot.isError || !lot.data) return <Alert severity="error">Lot not found</Alert>;
  const { header, compliance, openFlags } = lot.data;

  return (
    <Box>
      <Paper variant="outlined" sx={{ p: 2, mb: 2 }}>
        <Stack spacing={1}>
          <Stack direction="row" spacing={2} sx={{ alignItems: "center" }}>
            <Typography variant="h5">{header.lotNo}</Typography>
            <Chip size="small" label={header.status} color={lotStatusColor(header.status)} />
          </Stack>
          <Typography variant="body2" color="text.secondary">
            {header.itemCode} {header.itemName ? `· ${header.itemName}` : ""} · made {day(header.manufacturedAt)} · expires {day(header.expiresAt)}
          </Typography>
          <Stack direction="row" spacing={1} useFlexGap sx={{ flexWrap: "wrap" }}>
            {compliance.bpomRegNo && <Chip size="small" variant="outlined" label={`BPOM ${compliance.bpomRegNo}`} />}
            {compliance.halalRequired && <Chip size="small" variant="outlined" label="Halal required" />}
          </Stack>
          <Stack direction="row" spacing={1} sx={{ alignItems: "center" }}>
            <Typography variant="subtitle2">Open flags:</Typography>
            {openFlags.length === 0 ? <Typography variant="body2">No open flags</Typography> : <FlagChips flags={openFlags} />}
          </Stack>
        </Stack>
      </Paper>
      <LotArtSection lotId={id} />
      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 1 }}>
        <Tab value="checks" label="Checks" />
        <Tab value="holds" label="Holds" />
        <Tab value="trace" label="Trace" />
        {canPack && <Tab value="pack" label="Pack & release" />}
      </Tabs>
      {tab === "checks" && <LotChecksTab lotId={id} />}
      {tab === "holds" && <LotHoldsTab lot={lot.data} />}
      {tab === "trace" && <LotTraceTab lotId={id} lotNo={header.lotNo} />}
      {tab === "pack" && canPack && <PackReleaseTab lot={lot.data} />}
    </Box>
  );
}
