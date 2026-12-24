import { Box, Typography } from "@mui/material";
import type { PlantProfile } from "./types";

/** Every value a plant profile prints, so an approver can check them before approving. */
export default function ProfileDetails({ profile: p }: { profile: PlantProfile }) {
  const rows: [string, string | undefined][] = [
    ["Plant code", p.plantCode],
    ["Company name", p.companyName],
    ["Address", p.addressLines.join("\n")],
    ["Halal certificate ID", p.halalCertId ?? undefined],
    ["Shared-line allergens (Indonesian)", p.sharedLineAllergens.id],
    ["Shared-line allergens (English)", p.sharedLineAllergens.en],
    ["Effective from", p.effectiveFrom],
    ["Sample data", p.sample ? "Yes" : "No"],
  ];
  return (
    <Box sx={{ mt: 1 }}>
      {rows.map(([label, value]) => (
        <Box key={label} sx={{ mb: 1 }}>
          <Typography variant="caption" color="text.secondary">{label}</Typography>
          <Typography variant="body2" sx={{ whiteSpace: "pre-line" }}>{value || "—"}</Typography>
        </Box>
      ))}
    </Box>
  );
}
