import { useQuery } from "@tanstack/react-query";
import { Link as RouterLink } from "react-router-dom";
import { Alert, Box, Chip, Link, MenuItem, Stack, TextField, Typography } from "@mui/material";
import { useAuthStore } from "../../store/authStore";
import { orgApi } from "../org/api";
import { useMovements } from "../wo/hooks";
import type { ReleaseChoice, WorkOrder } from "../wo/types";
import { useProfiles, useWorkOrderPackaging } from "./hooks";
import SpecProofPanel from "./SpecProofPanel";
import { marketLabel } from "./specForm";

interface Props { workOrder: WorkOrder; choice: ReleaseChoice; onChange: (choice: ReleaseChoice) => void }

/** What a work order prints: the choices before release, the pinned art and its press proof after it. */
export default function WoPackagingSection(props: Props) {
  const canView = useAuthStore((s) => s.hasPermission("PACKAGING_VIEW"));
  const packaging = useWorkOrderPackaging(props.workOrder.id, canView);
  const data = packaging.data;
  if (!canView || !data?.kind) return null;
  return (
    <Box sx={{ my: 2 }}>
      <Typography variant="h6">Packaging</Typography>
      {data.problem && <Alert severity="warning">The packaging spec of this item has no approved version. Release is blocked until one is approved.</Alert>}
      {data.pin ? <Pinned {...props} kind={data.kind} pin={data.pin} /> : props.workOrder.status === "DRAFT" && <Choices {...props} kind={data.kind} markets={data.markets} />}
    </Box>
  );
}

function Choices({ workOrder, choice, onChange, kind, markets }: Props & { kind: string; markets: string[] }) {
  const conversion = kind === "CONVERSION";
  const profiles = useProfiles();
  const factories = useQuery({ queryKey: ["factories"], queryFn: orgApi.factories, enabled: conversion });
  const name = (id: string) => factories.data?.find((f) => f.id === id)?.name ?? "";
  const plants = (profiles.data ?? []).filter((p) => p.status === "ACTIVE");
  return (
    <Stack direction={{ xs: "column", sm: "row" }} spacing={2} sx={{ mt: 1, alignItems: "center" }}>
      {markets.length === 1 && <Typography>Release will pin the {marketLabel(markets[0])} art.</Typography>}
      {markets.length > 1 && (
        <TextField select size="small" label="Market" value={choice.market ?? ""} sx={{ minWidth: 200 }} onChange={(e) => onChange({ ...choice, market: e.target.value })}>
          {markets.map((m) => <MenuItem key={m} value={m}>{marketLabel(m)}</MenuItem>)}
        </TextField>
      )}
      {conversion && profiles.data && (
        <TextField select size="small" label="Print for plant" value={choice.printedForFactoryId ?? workOrder.factoryId} sx={{ minWidth: 260 }}
          onChange={(e) => onChange({ ...choice, printedForFactoryId: e.target.value })}>
          {!plants.some((p) => p.factoryId === workOrder.factoryId) && <MenuItem value={workOrder.factoryId}>This plant (no approved profile)</MenuItem>}
          {plants.map((p) => <MenuItem key={p.id} value={p.factoryId}>{p.plantCode} – {name(p.factoryId)}</MenuItem>)}
        </TextField>
      )}
    </Stack>
  );
}

function Pinned({ workOrder, kind, pin }: Props & { kind: string; pin: NonNullable<ReturnType<typeof useWorkOrderPackaging>["data"]>["pin"] & object }) {
  return (
    <>
      <Stack direction="row" spacing={1} sx={{ alignItems: "center", my: 1, flexWrap: "wrap" }}>
        <Typography>Pinned: {marketLabel(pin.market)} v{pin.versionNo}, plant {pin.plantCode}</Typography>
        {pin.sample && <Chip size="small" variant="outlined" label="Sample" />}
        <Link component={RouterLink} to={`/packaging/specs/${pin.specId}`}>Open spec</Link>
      </Stack>
      {pin.versionStatus !== "ACTIVE" && (
        <Alert severity="warning" sx={{ mb: 1 }}>The pinned art is no longer the approved one. Check with QA before printing or packing.</Alert>
      )}
      {kind === "CONVERSION" && <RunQuantities workOrder={workOrder} />}
      <SpecProofPanel specId={pin.specId} versionNo={pin.versionNo} factoryId={pin.plantFactoryId} />
    </>
  );
}

function RunQuantities({ workOrder }: { workOrder: WorkOrder }) {
  const movements = useMovements(workOrder.id);
  // Each scrap line keeps its own unit: film and ink cannot be added together.
  const scrap = (movements.data ?? []).filter((m) => m.kind === "SCRAP");
  return (
    <Box sx={{ mb: 1 }}>
      <Typography>Planned {workOrder.plannedQty} {workOrder.uom}, completed {workOrder.completedBaseQty}</Typography>
      {scrap.length > 0 && <Typography>Scrapped: {scrap.map((m) => `${m.qty} ${m.uom} ${m.itemCode}`).join(", ")}</Typography>}
    </Box>
  );
}
