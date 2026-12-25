import { useState } from "react";
import { Alert, Box, MenuItem, Stack, TextField } from "@mui/material";
import { useAuthStore, type Grant } from "../../store/authStore";
import type { LotDetail } from "../lots/types";
import { useFactories } from "../org/hooks";
import MapForm from "./MapForm";
import NetWeightForm from "./NetWeightForm";
import PackagingMatchCard from "./PackagingMatchCard";
import QaReleaseCard from "./QaReleaseCard";

/** The factories holding the lot that this person may act in. Legal entity and warehouse grants are left to the server. */
function factoriesOf(lot: LotDetail, grants: Grant[]): string[] {
  const holding = [...new Set((lot.stock.length ? lot.stock : lot.producedBy).map((s) => s.factoryId))];
  const factoryOnly = grants.length > 0 && grants.every((g) => g.scopeType === "FACTORY");
  return factoryOnly ? holding.filter((id) => grants.some((g) => g.scopeId === id)) : holding;
}

export default function PackReleaseTab({ lot }: { lot: LotDetail }) {
  const canCheck = useAuthStore((s) => s.hasPermission("PACK_CHECK"));
  const canRelease = useAuthStore((s) => s.hasPermission("QA_RELEASE"));
  const grants = useAuthStore((s) => s.profile?.grants);
  const factories = useFactories();
  const [chosen, setChosen] = useState("");
  const options = factoriesOf(lot, grants ?? []);
  const factoryId = chosen || (options.length === 1 ? options[0] : "");
  const name = (id: string) => {
    const f = factories.data?.find((x) => x.id === id);
    return f ? `${f.code} – ${f.name}` : id;
  };
  const lotId = lot.header.id;

  if (options.length === 0) return <Alert severity="info">None of your factories holds this lot.</Alert>;
  return (
    <Box>
      {options.length > 1 && (
        <TextField select label="Factory" size="small" sx={{ minWidth: 240, mb: 2 }} value={chosen} onChange={(e) => setChosen(e.target.value)}>
          {options.map((id) => <MenuItem key={id} value={id}>{name(id)}</MenuItem>)}
        </TextField>
      )}
      {factoryId && (
        <Stack key={factoryId} spacing={3}>
          <PackagingMatchCard lotId={lotId} factoryId={factoryId} open={["QUARANTINE", "EXPIRED"].includes(lot.header.status)} />
          {canCheck && (
            <Box sx={{ display: "grid", gap: 3, gridTemplateColumns: { xs: "1fr", md: "1fr 1fr" } }}>
              <NetWeightForm lotId={lotId} factoryId={factoryId} />
              <MapForm lotId={lotId} factoryId={factoryId} />
            </Box>
          )}
          {canRelease && <QaReleaseCard lotId={lotId} factoryId={factoryId} status={lot.header.status} />}
        </Stack>
      )}
    </Box>
  );
}
