import { useState } from "react";
import { Alert, Button, MenuItem, Stack, TextField, Typography } from "@mui/material";
import { packingApi } from "./api";
import CheckResult from "./CheckResult";
import { messageOf, useKeyedWrite } from "./hooks";

const percent = (text: string) => text !== "" && Number(text) >= 0 && Number(text) <= 100;

export default function MapForm({ lotId, factoryId }: { lotId: string; factoryId: string }) {
  const [o2, setO2] = useState("");
  const [co2, setCo2] = useState("");
  const [seal, setSeal] = useState("");
  const record = useKeyedWrite((body: Parameters<typeof packingApi.map>[1], key) => packingApi.map(lotId, body, key));

  return (
    <Stack spacing={2}>
      <Typography variant="h6">MAP gas</Typography>
      <TextField label="Oxygen O₂ (%)" type="number" size="small" value={o2} onChange={(e) => setO2(e.target.value)} />
      <TextField label="CO₂ (%, optional)" type="number" size="small" value={co2} onChange={(e) => setCo2(e.target.value)} />
      <TextField select label="Seal test" size="small" value={seal} onChange={(e) => setSeal(e.target.value)}>
        <MenuItem value="">Not done</MenuItem>
        <MenuItem value="true">Passed</MenuItem>
        <MenuItem value="false">Failed</MenuItem>
      </TextField>
      <Button variant="contained" sx={{ alignSelf: "flex-start" }} disabled={!percent(o2) || (co2 !== "" && !percent(co2)) || record.isPending}
        onClick={() => record.mutate({
          factoryId, o2Pct: Number(o2),
          ...(co2 ? { co2Pct: Number(co2) } : {}),
          ...(seal ? { sealTestPassed: seal === "true" } : {}),
        } as never)}>
        Record MAP
      </Button>
      {record.isError && <Alert severity="error">{messageOf(record.error)}</Alert>}
      {record.data && <CheckResult check={record.data} />}
    </Stack>
  );
}
