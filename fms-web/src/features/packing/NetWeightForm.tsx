import { useState } from "react";
import { Alert, Button, Stack, TextField, Typography } from "@mui/material";
import { packingApi } from "./api";
import CheckResult from "./CheckResult";
import { messageOf, useKeyedWrite } from "./hooks";

/** Weights are split on spaces and lines only, so "501,5" stays one weight. Null when any entry is not a weight. */
function weightsOf(text: string): number[] | null {
  const values = text.split(/[\s;]+/).map((t) => t.replace(/,$/, "")).filter(Boolean).map((t) => Number(t.replace(",", ".")));
  return values.length > 0 && values.every((v) => Number.isFinite(v) && v > 0) ? values : null;
}

export default function NetWeightForm({ lotId, factoryId }: { lotId: string; factoryId: string }) {
  const [weights, setWeights] = useState("");
  const [units, setUnits] = useState("");
  const record = useKeyedWrite((body: Parameters<typeof packingApi.netWeight>[1], key) => packingApi.netWeight(lotId, body, key));
  const values = weightsOf(weights);
  const unitsOk = units === "" || Number(units) > 0;

  return (
    <Stack spacing={2}>
      <Typography variant="h6">Net weight</Typography>
      <TextField label="Sample weights (g)" multiline minRows={3} value={weights} onChange={(e) => setWeights(e.target.value)}
        error={weights !== "" && !values} helperText="Separate with spaces or new lines" />
      <TextField label="Units in lot (optional)" type="number" size="small" value={units} onChange={(e) => setUnits(e.target.value)} />
      <Button variant="contained" sx={{ alignSelf: "flex-start" }} disabled={!values || !unitsOk || record.isPending}
        onClick={() => record.mutate({ factoryId, sampleWeightsG: values!, ...(units ? { unitsInLot: Number(units) } : {}) } as never)}>
        Record net weight
      </Button>
      {record.isError && <Alert severity="error">{messageOf(record.error)}</Alert>}
      {record.data && <CheckResult check={record.data} />}
    </Stack>
  );
}
