import { Box, Button, FormControlLabel, MenuItem, Paper, Stack, Switch, TextField, Typography } from "@mui/material";
import { useMemo, useState } from "react";
import FlatPrintPreview from "./FlatPrintPreview";
import { printPreview } from "./print";
import { buildSamplePayload, SAMPLE_FLAVORS, SAMPLE_PLANTS, SAMPLE_SIZES } from "./samples/samples";
import type { Brand, Market, Mode, PreviewWarning } from "./types";

const BRANDS: { value: Brand; label: string }[] = [
  { value: "VELO", label: "Velo" },
  { value: "LOKA", label: "Loka" },
  { value: "TEYA", label: "Teya" },
];
const MARKETS: { value: Market; label: string }[] = [
  { value: "DOMESTIC_ID", label: "Domestic (ID)" },
  { value: "EXPORT_SG", label: "Export (SG)" },
];

/** Tunes layouts with sample data: pick a brand, flavor, size, market and plant, and see the exact flat print. No API, router or store. */
export default function FlatPrintLab() {
  const [brand, setBrand] = useState<Brand>("LOKA");
  const [flavor, setFlavor] = useState(SAMPLE_FLAVORS.LOKA[0].code);
  const [size, setSize] = useState(SAMPLE_SIZES.LOKA[0].code);
  const [market, setMarket] = useState<Market>("DOMESTIC_ID");
  const [plant, setPlant] = useState("TNG");
  const [mode, setMode] = useState<Mode>("proof");
  const [guides, setGuides] = useState(false);
  const [warnings, setWarnings] = useState<PreviewWarning[]>([]);

  const payload = useMemo(
    () => buildSamplePayload({ brand, flavorCode: flavor, sizeCode: size, market, plantCode: plant }),
    [brand, flavor, size, market, plant],
  );

  const changeBrand = (b: Brand) => {
    setBrand(b);
    setFlavor(SAMPLE_FLAVORS[b][0].code);
    setSize(SAMPLE_SIZES[b][0].code);
  };

  return (
    <Box>
      <Paper variant="outlined" className="fp-no-print" sx={{ p: 2, mb: 2 }}>
        <Stack direction="row" spacing={2} useFlexGap sx={{ flexWrap: "wrap", alignItems: "center" }}>
          <TextField select size="small" label="Brand" value={brand} onChange={(e) => changeBrand(e.target.value as Brand)} sx={{ minWidth: 120 }}>
            {BRANDS.map((b) => <MenuItem key={b.value} value={b.value}>{b.label}</MenuItem>)}
          </TextField>
          <TextField select size="small" label="Flavor" value={flavor} onChange={(e) => setFlavor(e.target.value)} sx={{ minWidth: 200 }}>
            {SAMPLE_FLAVORS[brand].map((f) => <MenuItem key={f.code} value={f.code}>{f.name}</MenuItem>)}
          </TextField>
          <TextField select size="small" label="Size" value={size} onChange={(e) => setSize(e.target.value)} sx={{ minWidth: 110 }}>
            {SAMPLE_SIZES[brand].map((s) => <MenuItem key={s.code} value={s.code}>{s.display}</MenuItem>)}
          </TextField>
          <TextField select size="small" label="Market" value={market} onChange={(e) => setMarket(e.target.value as Market)} sx={{ minWidth: 150 }}>
            {MARKETS.map((m) => <MenuItem key={m.value} value={m.value}>{m.label}</MenuItem>)}
          </TextField>
          <TextField select size="small" label="Plant" value={plant} onChange={(e) => setPlant(e.target.value)} sx={{ minWidth: 100 }}>
            {Object.keys(SAMPLE_PLANTS).map((code) => <MenuItem key={code} value={code}>{code}</MenuItem>)}
          </TextField>
          <TextField select size="small" label="Mode" value={mode} onChange={(e) => setMode(e.target.value as Mode)} sx={{ minWidth: 110 }}>
            <MenuItem value="proof">Proof</MenuItem>
            <MenuItem value="press">Press</MenuItem>
          </TextField>
          <FormControlLabel control={<Switch checked={guides} onChange={(e) => setGuides(e.target.checked)} />} label="Slot guides" />
          <Button variant="contained" onClick={printPreview}>Print</Button>
        </Stack>
        <Typography variant="body2" sx={{ mt: 1.5 }} color={warnings.length > 0 ? "error" : "text.secondary"}>
          {warnings.length === 0 ? "No warnings" : warnings.map((w) => `${w.code} · ${w.slotId}${w.detail ? ` · ${w.detail}` : ""}`).join("   |   ")}
        </Typography>
      </Paper>
      <FlatPrintPreview payload={payload} mode={mode} showGuides={guides} expectedPlantCode={plant} onWarnings={setWarnings} />
    </Box>
  );
}
