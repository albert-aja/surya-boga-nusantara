import { createTheme, type Theme } from "@mui/material/styles";
import type { ThemeMode } from "./store/themeStore";

/** Values from docs/superpowers/specs/2026-12-24-ui-redesign-design.md. */
export function getAppTheme(mode: ThemeMode): Theme {
  const dark = mode === "dark";
  const border = dark ? "#263247" : "#e4e7ec";
  return createTheme({
    palette: {
      mode,
      primary: { main: dark ? "#9dbcf0" : "#0f2547" },
      secondary: { main: dark ? "#f2bd55" : "#e5a52d" },
      success: { main: dark ? "#5fd39a" : "#067647" },
      warning: { main: dark ? "#fb8c4b" : "#b54708" },
      error: { main: dark ? "#f97066" : "#b42318" },
      background: { default: dark ? "#0d1421" : "#f7f8fa", paper: dark ? "#151e2e" : "#ffffff" },
      text: { primary: dark ? "#e8edf5" : "#0f2547", secondary: dark ? "#9aa7bd" : "#667085" },
      divider: border,
    },
    typography: {
      fontFamily: 'Inter, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif',
      fontSize: 14,
      h5: { fontWeight: 600, fontSize: "1.35rem" },
      h6: { fontWeight: 600, fontSize: "1.05rem" },
      button: { textTransform: "none", fontWeight: 500 },
    },
    shape: { borderRadius: 10 },
    components: {
      MuiCssBaseline: { styleOverrides: { body: { fontVariantNumeric: "tabular-nums" } } },
      MuiButton: { defaultProps: { disableElevation: true } },
      MuiCard: { defaultProps: { variant: "outlined" } },
      // Cards and panels are drawn with a border; menus and dialogs (higher elevations) keep their shadow.
      MuiPaper: {
        styleOverrides: {
          root: { backgroundImage: "none" },
          elevation1: { boxShadow: "none", border: `1px solid ${border}` },
        },
      },
      MuiTableCell: { styleOverrides: { head: { fontWeight: 500, color: dark ? "#9aa7bd" : "#667085" } } },
    },
  });
}
