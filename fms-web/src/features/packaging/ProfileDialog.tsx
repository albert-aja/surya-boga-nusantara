import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Stack, TextField } from "@mui/material";
import { orgApi } from "../org/api";
import { useSaveProfile } from "./hooks";
import { emptyForm } from "./specForm";
import type { PlantProfile } from "./types";

const PLANT_CODE = /^[A-Z]{2,8}$/;
const ADDRESS_LINES = 6;
const messageOf = (e: unknown) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? "The profile could not be saved";

/** Creates a plant print profile, or edits a draft one. A draft may be unfinished; a submit checks it is complete. */
export default function ProfileDialog({ open, onClose, profile }: { open: boolean; onClose: () => void; profile?: PlantProfile }) {
  const factories = useQuery({ queryKey: ["factories"], queryFn: orgApi.factories });
  const save = useSaveProfile(profile?.id);
  const [form, setForm] = useState(() => ({
    factoryId: profile?.factoryId ?? "",
    plantCode: profile?.plantCode ?? "",
    companyName: profile?.companyName ?? "",
    lines: Array.from({ length: ADDRESS_LINES }, (_, i) => profile?.addressLines[i] ?? ""),
    halalCertId: profile?.halalCertId ?? "",
    allergensId: profile?.sharedLineAllergens.id ?? "",
    allergensEn: profile?.sharedLineAllergens.en ?? "",
    effectiveFrom: profile?.effectiveFrom ?? emptyForm("DOMESTIC_ID").effectiveFrom,
    sample: profile?.sample ?? false,
  }));
  const [error, setError] = useState<string | null>(null);
  const set = <K extends keyof typeof form>(key: K, value: (typeof form)[K]) => setForm((f) => ({ ...f, [key]: value }));
  const canSave = !!form.factoryId && PLANT_CODE.test(form.plantCode) && !!form.effectiveFrom && !save.isPending;

  const submit = async () => {
    setError(null);
    try {
      await save.mutateAsync({
        factoryId: form.factoryId, plantCode: form.plantCode, companyName: form.companyName.trim(),
        addressLines: form.lines.map((l) => l.trim()).filter(Boolean), halalCertId: form.halalCertId.trim(),
        sharedLineAllergens: { id: form.allergensId.trim(), en: form.allergensEn.trim() }, effectiveFrom: form.effectiveFrom, sample: form.sample,
      });
      onClose();
    } catch (e) {
      setError(messageOf(e));
    }
  };

  const field = (label: string, key: "companyName" | "halalCertId" | "allergensId" | "allergensEn", max: number) => (
    <TextField size="small" fullWidth label={label} value={form[key]} onChange={(e) => set(key, e.target.value)} slotProps={{ htmlInput: { maxLength: max } }} />
  );

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{profile ? "Edit plant print profile" : "New plant print profile"}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField select size="small" label="Factory" value={factories.data ? form.factoryId : ""} disabled={!!profile}
            onChange={(e) => set("factoryId", e.target.value)}>
            {(factories.data ?? []).map((f) => <MenuItem key={f.id} value={f.id}>{f.name}</MenuItem>)}
          </TextField>
          <TextField size="small" label="Plant code" value={form.plantCode} onChange={(e) => set("plantCode", e.target.value.toUpperCase())}
            helperText="2 to 8 capital letters, for example TNG" slotProps={{ htmlInput: { maxLength: 8 } }} />
          {field("Company name", "companyName", 150)}
          {form.lines.map((line, i) => (
            <TextField key={i} size="small" label={`Address line ${i + 1}`} value={line} slotProps={{ htmlInput: { maxLength: 150 } }}
              onChange={(e) => set("lines", form.lines.map((l, n) => (n === i ? e.target.value : l)))} />
          ))}
          {field("Halal certificate ID", "halalCertId", 60)}
          {field("Shared-line allergens (Indonesian)", "allergensId", 300)}
          {field("Shared-line allergens (English)", "allergensEn", 300)}
          <TextField type="date" size="small" label="Effective from" value={form.effectiveFrom} onChange={(e) => set("effectiveFrom", e.target.value)}
            slotProps={{ inputLabel: { shrink: true } }} />
          <FormControlLabel control={<Checkbox checked={form.sample} onChange={(e) => set("sample", e.target.checked)} />} label="Sample data (not real regulatory values)" />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!canSave} onClick={() => void submit()}>Save draft</Button>
      </DialogActions>
    </Dialog>
  );
}
