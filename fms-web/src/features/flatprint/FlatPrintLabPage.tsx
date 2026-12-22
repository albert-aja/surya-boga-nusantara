import { Box, Typography } from "@mui/material";
import FlatPrintLab from "./FlatPrintLab";

export default function FlatPrintLabPage() {
  return (
    <Box>
      <Typography variant="h5" className="fp-no-print" sx={{ mb: 0.5 }}>Packaging layout lab</Typography>
      <Typography variant="body2" className="fp-no-print" color="text.secondary" sx={{ mb: 2 }}>
        Sample data only. Use it to check that every slot sits inside its box on each plate.
      </Typography>
      <FlatPrintLab />
    </Box>
  );
}
