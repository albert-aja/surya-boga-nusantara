import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, TextField, Typography } from "@mui/material";
import { lotsApi } from "./api";

const errorMsg = (e: unknown) =>
  (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? "The override failed";

/** Mounted only while open, so each opening gets a fresh idempotency key. */
export default function OverrideHoldDialog({ lotId, onClose }: { lotId: string; onClose: () => void }) {
  const qc = useQueryClient();
  const [reason, setReason] = useState("");
  const [touched, setTouched] = useState(false);
  const [key] = useState(() => crypto.randomUUID());
  const blank = reason.trim() === "";

  const override = useMutation({
    mutationFn: () => lotsApi.overrideHold(lotId, reason.trim(), key),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ["lot", lotId] });
      onClose();
    },
  });

  const confirm = () => {
    setTouched(true);
    if (!blank) override.mutate();
  };

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Override compliance hold</DialogTitle>
      <DialogContent>
        <Typography variant="body2" sx={{ mb: 2 }}>
          Two people are needed. The first records a request; a different person then approves it, which releases the lot for use even
          though its compliance check failed. Both reasons are kept in the audit log.
        </Typography>
        {override.isError && <Alert severity="error" sx={{ mb: 2 }}>{errorMsg(override.error)}</Alert>}
        <TextField
          label="Reason"
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          multiline
          minRows={2}
          fullWidth
          error={touched && blank}
          helperText={touched && blank ? "Give a reason" : undefined}
        />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" color="warning" disabled={override.isPending} onClick={confirm}>Confirm override</Button>
      </DialogActions>
    </Dialog>
  );
}
