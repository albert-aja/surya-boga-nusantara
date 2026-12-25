import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Button, Paper, Stack, TextField, Typography } from "@mui/material";
import { packingApi } from "./api";
import { messageOf, useKeyedWrite } from "./hooks";

const MIN_NOTE = 10;

export default function QaReleaseCard({ lotId, factoryId, status }: { lotId: string; factoryId: string; status: string }) {
  const waiting = status === "QUARANTINE";
  const eligibility = useQuery({
    queryKey: ["qa-eligibility", lotId, factoryId], queryFn: () => packingApi.qa.eligibility(lotId, factoryId), enabled: waiting,
  });
  const release = useKeyedWrite((body: { factoryId: string; note: string; deviceTime: string }, key) =>
    packingApi.qa.release(lotId, { factoryId: body.factoryId, note: body.note }, key));
  const [note, setNote] = useState("");
  const blockers = eligibility.data?.blockers ?? [];
  const ready = eligibility.isSuccess && blockers.length === 0;

  return (
    <Paper variant="outlined" sx={{ p: 2 }}>
      <Stack spacing={2}>
        <Typography variant="h6">QA release</Typography>
        {!waiting && <Typography color="text.secondary">This lot is not waiting for release (status is {status}).</Typography>}
        {waiting && (
          <>
            {eligibility.isError && <Alert severity="warning">{messageOf(eligibility.error)}</Alert>}
            {ready && <Alert severity="success">Ready to release.</Alert>}
            {blockers.map((b) => <Alert key={`${b.code}-${b.message}`} severity="warning">{b.message}</Alert>)}
            <TextField label="Release note" multiline minRows={2} value={note} onChange={(e) => setNote(e.target.value)}
              helperText={`At least ${MIN_NOTE} characters`} />
            <Button variant="contained" sx={{ alignSelf: "flex-start" }}
              disabled={!ready || note.trim().length < MIN_NOTE || release.isPending}
              onClick={() => release.mutate({ factoryId, note: note.trim() } as never, { onError: () => eligibility.refetch() })}>
              Release lot
            </Button>
            {release.isError && <Alert severity="error">{messageOf(release.error)}</Alert>}
          </>
        )}
      </Stack>
    </Paper>
  );
}
