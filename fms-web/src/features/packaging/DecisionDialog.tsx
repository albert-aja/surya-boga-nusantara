import { useState, type ReactNode } from "react";
import { Button, Dialog, DialogActions, DialogContent, DialogTitle, TextField, Typography } from "@mui/material";

interface Props {
  open: boolean;
  title: string;
  confirmLabel: string;
  requireNote: boolean;
  hint?: string;
  danger?: boolean;
  /** What is being decided, shown above the note. */
  details?: ReactNode;
  onClose: () => void;
  /** Return false to keep the dialog open (the action failed). */
  onConfirm: (note: string) => Promise<boolean> | void;
}

/** Confirms an approve, reject or retire, with an optional or required note. */
export default function DecisionDialog({ open, title, confirmLabel, requireNote, hint, danger, details, onClose, onConfirm }: Props) {
  const [note, setNote] = useState("");
  const [missing, setMissing] = useState(false);
  const close = () => { setNote(""); setMissing(false); onClose(); };
  const confirm = async () => {
    if (requireNote && !note.trim()) {
      setMissing(true);
      return;
    }
    if ((await onConfirm(note.trim())) !== false) close();
  };
  return (
    <Dialog open={open} onClose={close} fullWidth maxWidth="xs">
      <DialogTitle>{title}</DialogTitle>
      <DialogContent>
        {details}
        <TextField autoFocus margin="dense" fullWidth label={requireNote ? "Note (required)" : "Note (optional)"} value={note}
          onChange={(e) => setNote(e.target.value)} error={missing} helperText={missing ? "A note is required" : undefined}
          slotProps={{ htmlInput: { maxLength: 500 } }} />
        {hint && <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>{hint}</Typography>}
      </DialogContent>
      <DialogActions>
        <Button onClick={close}>Back</Button>
        <Button variant="contained" color={danger ? "error" : "primary"} onClick={() => void confirm()}>{confirmLabel}</Button>
      </DialogActions>
    </Dialog>
  );
}
