import { useState } from "react";
import { Link as RouterLink, useNavigate } from "react-router-dom";
import {
  Box, Button, Chip, Link, MenuItem, Paper, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField, Typography,
} from "@mui/material";
import { useAuthStore } from "../../store/authStore";
import { useSpecs } from "./hooks";
import SpecEditorDialog from "./SpecEditorDialog";
import { marketLabel, MARKETS } from "./specForm";
import { specStatusColor, specStatusLabel } from "./statusColor";
import type { SpecStatus, SpecSummary } from "./types";

const chip = (no: number, status: SpecStatus) => <Chip size="small" color={specStatusColor(status)} label={`v${no} ${specStatusLabel(status)}`} />;

/** The version in force and, when a newer one is being worked on, that one too. */
function Versions({ s }: { s: SpecSummary }) {
  return (
    <Stack direction="row" spacing={1}>
      {s.currentVersionNo !== null && s.currentStatus && chip(s.currentVersionNo, s.currentStatus)}
      {s.latestVersionNo !== s.currentVersionNo && chip(s.latestVersionNo, s.latestStatus)}
    </Stack>
  );
}

export default function SpecListPage() {
  const canManage = useAuthStore((st) => st.hasOrgWide("PACKAGING_MANAGE"));
  const navigate = useNavigate();
  const [search, setSearch] = useState("");
  const [brand, setBrand] = useState("");
  const [market, setMarket] = useState("");
  const [formOpen, setFormOpen] = useState(false);
  const list = useSpecs({ brand: brand || undefined, market: market || undefined });
  const q = search.trim().toLowerCase();
  const rows = (list.data ?? []).filter((s) => !q || s.itemCode.toLowerCase().includes(q) || s.itemName.toLowerCase().includes(q));

  const filter = (label: string, value: string, set: (v: string) => void, all: string, options: { code: string; label: string }[]) => (
    <TextField select size="small" label={label} value={value} onChange={(e) => set(e.target.value)} sx={{ minWidth: 160 }}>
      <MenuItem value="">{all}</MenuItem>
      {options.map((o) => <MenuItem key={o.code} value={o.code}>{o.label}</MenuItem>)}
    </TextField>
  );

  return (
    <Box>
      <Stack direction="row" sx={{ alignItems: "center", justifyContent: "space-between", mb: 2 }}>
        <Typography variant="h5">Packaging specs</Typography>
        {canManage && <Button variant="contained" onClick={() => setFormOpen(true)}>New spec</Button>}
      </Stack>
      <Stack direction="row" spacing={2} sx={{ mb: 2, flexWrap: "wrap" }}>
        <TextField label="Search" size="small" value={search} onChange={(e) => setSearch(e.target.value)} sx={{ minWidth: 260 }} />
        {filter("Brand", brand, setBrand, "All brands", ["VELO", "LOKA", "TEYA"].map((b) => ({ code: b, label: b })))}
        {filter("Market", market, setMarket, "All markets", [...MARKETS])}
      </Stack>
      <TableContainer component={Paper}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Product</TableCell><TableCell>Name</TableCell><TableCell>Market</TableCell><TableCell>Brand</TableCell>
              <TableCell>Flavor</TableCell><TableCell>Size</TableCell><TableCell>Versions</TableCell><TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {rows.map((s) => (
              <TableRow key={s.id} hover>
                <TableCell><Link component={RouterLink} to={`/packaging/specs/${s.id}`}>{s.itemCode}</Link></TableCell>
                <TableCell>{s.itemName}</TableCell>
                <TableCell>{marketLabel(s.market)}</TableCell>
                <TableCell>{s.brand}</TableCell>
                <TableCell>{s.flavorCode}</TableCell>
                <TableCell>{s.sizeCode}</TableCell>
                <TableCell><Versions s={s} /></TableCell>
                <TableCell>{(s.currentVersionNo ? s.currentSample : s.sample) && <Chip size="small" variant="outlined" label="Sample" />}</TableCell>
              </TableRow>
            ))}
            {list.data && rows.length === 0 && <TableRow><TableCell colSpan={8}>No packaging specs to show.</TableCell></TableRow>}
            {list.isError && <TableRow><TableCell colSpan={8}>Could not load the packaging specs.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>
      {canManage && formOpen && (
        <SpecEditorDialog open mode="create" onClose={() => setFormOpen(false)} onCreated={(id) => void navigate(`/packaging/specs/${id}`)} />
      )}
    </Box>
  );
}
