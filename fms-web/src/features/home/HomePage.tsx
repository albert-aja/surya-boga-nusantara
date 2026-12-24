import { Box, Typography } from "@mui/material";
import { useAuthStore } from "../../store/authStore";
import AttentionSection from "./AttentionSection";
import { ColdRoomChart, DowntimeChart, OeeChart, OutputChart } from "./Charts";

const words = (code: string) => code.charAt(0) + code.slice(1).toLowerCase().replaceAll("_", " ");

export default function HomePage() {
  const profile = useAuthStore((s) => s.profile);
  const can = useAuthStore((s) => s.hasPermission);
  const grants = profile?.grants ?? [];
  const reports = can("REPORT_VIEW") && can("WO_VIEW");

  return (
    <>
      <Typography variant="h5">Welcome{profile ? `, ${profile.fullName}` : ""}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>
        {grants.length === 0
          ? "You have no active access. Ask an administrator for a role."
          : grants.map((g) => `${words(g.roleCode)} · ${g.scopeType === "ORG" ? "Whole organization" : g.scopeName ?? g.scopeId}`).join(", ")}
      </Typography>
      <AttentionSection />
      <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "minmax(0, 1fr)", lg: "repeat(2, minmax(0, 1fr))" } }}>
        {reports && <OutputChart />}
        {reports && <OeeChart />}
        {can("DOWNTIME_VIEW") && <DowntimeChart />}
        {can("COLD_VIEW") && can("ORG_VIEW") && <ColdRoomChart />}
      </Box>
    </>
  );
}
