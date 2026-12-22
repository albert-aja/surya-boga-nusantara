import { CssBaseline, ThemeProvider } from "@mui/material";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import FlatPrintLab from "./features/flatprint/FlatPrintLab";
import { getAppTheme } from "./theme";

// Dev-only entry (flatprint-lab.html): no login, no API, so the layouts can be checked visually.
createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <ThemeProvider theme={getAppTheme("light")}>
      <CssBaseline />
      <div style={{ padding: 16 }}>
        <FlatPrintLab />
      </div>
    </ThemeProvider>
  </StrictMode>,
);
