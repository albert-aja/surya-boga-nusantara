import { useMemo, useState } from "react";
import { Link as RouterLink } from "react-router-dom";
import {
  Alert, Box, Button, Chip, Link, MenuItem, Paper, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField, Typography,
} from "@mui/material";
import { useLots } from "./hooks";
import { lotStatusColor } from "./statusColor";

/** The backend pages GET /api/v1/stock/lots 50 at a time. */
const PAGE_SIZE = 50;
const STATUSES = ["AVAILABLE", "QUARANTINE", "REJECTED", "EXPIRED"];
const label = (s: string) => s.charAt(0) + s.slice(1).toLowerCase();
const day = (iso: string | null) => (iso ? iso.slice(0, 10) : "—");

export default function LotListPage() {
  const [status, setStatus] = useState("");
  const [page, setPage] = useState(0);
  const lots = useLots(page);

  const rows = useMemo(() => {
    const filtered = (lots.data ?? []).filter((l) => !status || l.status === status);
    // Soonest expiry first; lots with no expiry go last.
    return [...filtered].sort((a, b) => {
      if (a.expiresAt === b.expiresAt) return a.lotNo.localeCompare(b.lotNo);
      if (!a.expiresAt) return 1;
      if (!b.expiresAt) return -1;
      return a.expiresAt.localeCompare(b.expiresAt);
    });
  }, [lots.data, status]);

  return (
    <Box>
      <Stack direction="row" sx={{ alignItems: "center", justifyContent: "space-between", mb: 2 }}>
        <Typography variant="h5">Lots</Typography>
        <TextField select size="small" label="Status" value={status} onChange={(e) => setStatus(e.target.value)} sx={{ minWidth: 160 }}>
          <MenuItem value="">All</MenuItem>
          {STATUSES.map((s) => <MenuItem key={s} value={s}>{label(s)}</MenuItem>)}
        </TextField>
      </Stack>
      {lots.isError && <Alert severity="error" sx={{ mb: 2 }}>Could not load lots</Alert>}
      <TableContainer component={Paper} variant="outlined">
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Lot</TableCell>
              <TableCell>Item</TableCell>
              <TableCell>Status</TableCell>
              <TableCell>Made</TableCell>
              <TableCell>Expires</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {rows.map((l) => (
              <TableRow key={l.id} hover>
                <TableCell><Link component={RouterLink} to={`/lots/${l.id}`}>{l.lotNo}</Link></TableCell>
                <TableCell>{l.itemCode}</TableCell>
                <TableCell><Chip size="small" label={label(l.status)} color={lotStatusColor(l.status)} /></TableCell>
                <TableCell>{day(l.manufacturedAt)}</TableCell>
                <TableCell>{day(l.expiresAt)}</TableCell>
              </TableRow>
            ))}
            {!lots.isLoading && !lots.isError && rows.length === 0 && (
              <TableRow><TableCell colSpan={5}>No lots</TableCell></TableRow>
            )}
          </TableBody>
        </Table>
      </TableContainer>
      <Stack direction="row" spacing={2} sx={{ alignItems: "center", justifyContent: "flex-end", mt: 1 }}>
        <Typography variant="body2" color="text.secondary">
          Page {page + 1} · lots are in item order; the status filter and expiry order apply to this page only
        </Typography>
        <Button size="small" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous page</Button>
        <Button size="small" disabled={(lots.data?.length ?? 0) < PAGE_SIZE} onClick={() => setPage(page + 1)}>Next page</Button>
      </Stack>
    </Box>
  );
}
