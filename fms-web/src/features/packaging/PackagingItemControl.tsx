import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Box, Button, MenuItem, Stack, TextField, Typography } from "@mui/material";
import { useAuthStore } from "../../store/authStore";
import { itemsApi } from "../items/api";
import { useSetPackagingItem } from "./hooks";

const messageOf = (e: unknown) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? "Could not set the packaging item";

/** The PACKAGING item this spec is printed on. Conversion runs and supplier lots are found through it. */
export default function PackagingItemControl({ specId, itemId }: { specId: string; itemId: string | null }) {
  const canManage = useAuthStore((s) => s.hasOrgWide("PACKAGING_MANAGE"));
  const items = useQuery({ queryKey: ["items", { kind: "PACKAGING" }], queryFn: () => itemsApi.list({ kind: "PACKAGING" }) });
  const save = useSetPackagingItem(specId);
  const [editing, setEditing] = useState(false);
  const item = items.data?.find((i) => i.id === itemId);

  const choose = (next: string) => {
    setEditing(false);
    save.mutate(next || null);
  };

  return (
    <Box sx={{ mb: 1 }}>
      <Stack direction="row" spacing={1} sx={{ alignItems: "center" }}>
        <Typography color="text.secondary">Printed packaging: {item ? `${item.code} – ${item.name}` : itemId ? "…" : "none"}</Typography>
        {canManage && !editing && <Button size="small" onClick={() => setEditing(true)}>Change</Button>}
      </Stack>
      {editing && items.data && (
        <TextField select size="small" label="Printed packaging item" value={item ? item.id : ""} sx={{ minWidth: 320, mt: 1 }} onChange={(e) => choose(e.target.value)}>
          <MenuItem value="">None</MenuItem>
          {items.data.map((i) => <MenuItem key={i.id} value={i.id}>{i.code} – {i.name}</MenuItem>)}
        </TextField>
      )}
      {save.isError && <Alert severity="error" sx={{ mt: 1 }}>{messageOf(save.error)}</Alert>}
    </Box>
  );
}
