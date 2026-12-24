import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  Alert, Box, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, FormGroup, MenuItem, Stack, TextField, Typography,
} from "@mui/material";
import { HANDLING_LABELS } from "../flatprint/handlingLabels";
import type { Brand, Lang } from "../flatprint/types";
import { itemsApi } from "../items/api";
import { useCreateSpec, useNewSpecVersion, useUpdateSpecVersion } from "./hooks";
import {
  contentToForm, emptyForm, emptyRow, flavorsOf, formLimits, formToContent, isVolumeBrand, MARKETS, type FormRow, type SpecForm,
} from "./specForm";
import type { SpecVersion } from "./types";

type Props = { open: boolean; onClose: () => void } & (
  | { mode: "create"; itemId?: string; market?: string; onCreated?: (specId: string) => void }
  | { mode: "edit"; specId: string; market: string; version: SpecVersion }
  | { mode: "newVersion"; specId: string; market: string; from: SpecVersion; onSaved?: (versionNo: number) => void });

const BRANDS: Brand[] = ["VELO", "LOKA", "TEYA"];
const LANGUAGES: { code: Lang; label: string }[] = [{ code: "id", label: "Indonesian" }, { code: "en", label: "English" }];
const TITLES = { create: "New packaging spec", edit: "Edit draft", newVersion: "New version" } as const;

const messageOf = (e: unknown) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? "The spec could not be saved";

export default function SpecEditorDialog(props: Props) {
  const { open, onClose } = props;
  const creating = props.mode === "create";
  const [market, setMarket] = useState(props.market ?? "DOMESTIC_ID");
  const [itemId, setItemId] = useState(props.mode === "create" ? props.itemId ?? "" : "");
  const [packagingItemId, setPackagingItemId] = useState("");
  const [form, setForm] = useState<SpecForm>(() => {
    if (props.mode === "edit") return contentToForm(props.version.content, props.version);
    if (props.mode === "newVersion") {
      return contentToForm(props.from.content, { effectiveFrom: emptyForm(props.market).effectiveFrom, sample: props.from.sample });
    }
    return emptyForm(props.market ?? "DOMESTIC_ID");
  });
  const [error, setError] = useState<string | null>(null);

  const items = useQuery({ queryKey: ["items", { kind: "FINISHED_GOOD" }], queryFn: () => itemsApi.list({ kind: "FINISHED_GOOD" }), enabled: creating });
  const printed = useQuery({ queryKey: ["items", { kind: "PACKAGING" }], queryFn: () => itemsApi.list({ kind: "PACKAGING" }), enabled: creating });
  const create = useCreateSpec();
  const update = useUpdateSpecVersion(props.mode === "edit" ? props.specId : "", props.mode === "edit" ? props.version.versionNo : 0);
  const newVersion = useNewSpecVersion(props.mode === "newVersion" ? props.specId : "");
  const saving = create.isPending || update.isPending || newVersion.isPending;

  const domestic = market === "DOMESTIC_ID";
  const netLabel = isVolumeBrand(form.brand) ? "Net volume" : "Net weight";
  const servings = Number(form.servings);
  const canSave = (!creating || !!itemId) && !!form.sizeCode.trim() && !!form.netDisplay.trim() && Number.isInteger(servings) && servings >= 1
    && form.languages.length >= 1 && !!form.effectiveFrom;

  const set = <K extends keyof SpecForm>(key: K, value: SpecForm[K]) => setForm((f) => ({ ...f, [key]: value }));
  const setRow = (i: number, key: keyof FormRow, value: string) => set("rows", form.rows.map((r, n) => (n === i ? { ...r, [key]: value } : r)));
  const toggle = <T extends string>(all: T[], value: T, on: boolean) => (on ? [...all, value] : all.filter((x) => x !== value));

  const changeMarket = (next: string) => {
    setMarket(next);
    setForm((f) => ({ ...f, languages: emptyForm(next).languages }));
  };

  const save = async () => {
    setError(null);
    const input = { effectiveFrom: form.effectiveFrom, sample: form.sample, content: formToContent(form, market) };
    try {
      if (props.mode === "edit") await update.mutateAsync(input);
      else if (props.mode === "newVersion") {
        // Awaited first: an optional call would skip the save itself when nobody listens.
        const saved = await newVersion.mutateAsync(input);
        props.onSaved?.(saved.versionNo);
      }
      else {
        const made = await create.mutateAsync({ ...input, itemId, market, packagingItemId: packagingItemId || undefined });
        props.onCreated?.(made.summary.id);
      }
      onClose();
    } catch (e) {
      setError(messageOf(e));
    }
  };

  const field = (label: string, key: keyof SpecForm, max: number, extra: object = {}) => (
    <TextField size="small" fullWidth label={label} value={form[key] as string} onChange={(e) => set(key, e.target.value as never)}
      slotProps={{ htmlInput: { maxLength: max } }} {...extra} />
  );
  const pair = (label: string, idKey: keyof SpecForm, enKey: keyof SpecForm, max: number, extra: object = {}) => (
    <Stack direction={{ xs: "column", sm: "row" }} spacing={2}>
      {field(`${label} (Indonesian)`, idKey, max, extra)}
      {field(`${label} (English)`, enKey, max, extra)}
    </Stack>
  );
  const heading = (t: string) => <Typography variant="subtitle2" sx={{ mt: 1 }}>{t}</Typography>;
  const rowField = (i: number, label: string, key: keyof FormRow, max: number) => (
    <TextField size="small" label={label} value={form.rows[i][key]} onChange={(e) => setRow(i, key, e.target.value)} slotProps={{ htmlInput: { maxLength: max } }} />
  );

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{TITLES[props.mode]}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}

          {heading("Identity")}
          {creating && (
            <Stack direction={{ xs: "column", sm: "row" }} spacing={2}>
              <TextField select size="small" fullWidth label="Product" value={items.data ? itemId : ""} disabled={props.mode === "create" && !!props.itemId}
                onChange={(e) => setItemId(e.target.value)}>
                {(items.data ?? []).map((i) => <MenuItem key={i.id} value={i.id}>{i.code} – {i.name}</MenuItem>)}
              </TextField>
              <TextField select size="small" fullWidth label="Market" value={market} disabled={!!props.market} onChange={(e) => changeMarket(e.target.value)}>
                {MARKETS.map((m) => <MenuItem key={m.code} value={m.code}>{m.label}</MenuItem>)}
              </TextField>
            </Stack>
          )}
          {creating && (
            <TextField select size="small" fullWidth label="Printed packaging item (optional)" value={packagingItemId} onChange={(e) => setPackagingItemId(e.target.value)}>
              <MenuItem value="">None</MenuItem>
              {(printed.data ?? []).map((i) => <MenuItem key={i.id} value={i.id}>{i.code} – {i.name}</MenuItem>)}
            </TextField>
          )}
          <Stack direction={{ xs: "column", sm: "row" }} spacing={2}>
            <TextField select size="small" fullWidth label="Brand" value={form.brand}
              onChange={(e) => { const brand = e.target.value as Brand; setForm((f) => ({ ...f, brand, flavorCode: flavorsOf(brand)[0].code })); }}>
              {BRANDS.map((b) => <MenuItem key={b} value={b}>{b}</MenuItem>)}
            </TextField>
            <TextField select size="small" fullWidth label="Flavor" value={form.flavorCode} onChange={(e) => set("flavorCode", e.target.value)}>
              {flavorsOf(form.brand).map((f) => <MenuItem key={f.code} value={f.code}>{f.code}</MenuItem>)}
            </TextField>
            <TextField type="date" size="small" fullWidth label="Effective from" value={form.effectiveFrom}
              onChange={(e) => set("effectiveFrom", e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
          </Stack>
          <FormControlLabel control={<Checkbox checked={form.sample} onChange={(e) => set("sample", e.target.checked)} />} label="Sample data (not real regulatory values)" />

          {heading("Recipe")}
          {pair("Flavor name", "flavorNameId", "flavorNameEn", formLimits.name)}
          {pair("Ingredients", "ingredientsId", "ingredientsEn", formLimits.text, { multiline: true, minRows: 2, helperText: "Write **word** around an allergen" })}
          {pair("Allergens", "allergensId", "allergensEn", formLimits.text, { helperText: "Separate with commas" })}
          {field("Serving size", "servingSize", formLimits.short)}
          {form.rows.map((_, i) => (
            <Box key={i} sx={{ display: "grid", gap: 1, gridTemplateColumns: { xs: "1fr 1fr", sm: "2fr 2fr 1fr 1fr 1fr auto" } }}>
              {rowField(i, `Nutrient ${i + 1} (Indonesian)`, "labelId", formLimits.name)}
              {rowField(i, `Nutrient ${i + 1} (English)`, "labelEn", formLimits.name)}
              {rowField(i, `Per 100 (${i + 1})`, "per100", formLimits.short)}
              {rowField(i, `Per serving (${i + 1})`, "perServing", formLimits.short)}
              {rowField(i, `%AKG (${i + 1})`, "akgPct", formLimits.short)}
              <Button size="small" color="error" aria-label={`Remove nutrient ${i + 1}`} onClick={() => set("rows", form.rows.filter((_r, n) => n !== i))}>Remove</Button>
            </Box>
          ))}
          <Button size="small" sx={{ alignSelf: "flex-start" }} onClick={() => set("rows", [...form.rows, emptyRow()])}>Add nutrient</Button>

          {heading("Pack")}
          <Stack direction={{ xs: "column", sm: "row" }} spacing={2}>
            {field("Size code", "sizeCode", formLimits.short)}
            {field(netLabel, "netDisplay", formLimits.short)}
            {field("Servings per pack", "servings", 4, { type: "number" })}
          </Stack>

          {heading("Market")}
          <FormGroup row>
            {LANGUAGES.map((l) => (
              <FormControlLabel key={l.code} label={l.label}
                control={<Checkbox checked={form.languages.includes(l.code)} onChange={(e) => set("languages", toggle(form.languages, l.code, e.target.checked))} />} />
            ))}
          </FormGroup>
          <FormGroup row>
            {Object.entries(HANDLING_LABELS).map(([code, label]) => (
              <FormControlLabel key={code} label={label.en}
                control={<Checkbox checked={form.handling.includes(code)} onChange={(e) => set("handling", toggle(form.handling, code, e.target.checked))} />} />
            ))}
          </FormGroup>
          {pair("Consumer care", "careId", "careEn", formLimits.text)}
          {domestic ? (
            <Stack direction={{ xs: "column", sm: "row" }} spacing={2}>
              {field("SNI", "sni", formLimits.text)}
              {field("BPOM QR content", "qr", formLimits.qr)}
            </Stack>
          ) : (
            <Stack direction={{ xs: "column", sm: "row" }} spacing={2}>
              {field("Importer", "importer", formLimits.text)}
              {field("Product of", "productOf", formLimits.text)}
            </Stack>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!canSave || saving} onClick={() => void save()}>Save draft</Button>
      </DialogActions>
    </Dialog>
  );
}
