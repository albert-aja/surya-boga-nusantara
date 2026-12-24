import { useQuery } from "@tanstack/react-query";
import { Link as RouterLink } from "react-router-dom";
import { Box, Card, CardActionArea, CardContent, Chip, Link, Typography } from "@mui/material";
import { lotStatusColor } from "../lots/statusColor";
import { useAuthStore } from "../../store/authStore";
import { homeApi } from "./api";

const words = (s: string) => s.charAt(0) + s.slice(1).toLowerCase().replaceAll("_", " ");

function Tile({ to, label, value }: { to: string; label: string; value: number | undefined }) {
  return (
    <Card>
      <CardActionArea component={RouterLink} to={to}>
        <CardContent>
          <Typography variant="h4" component="div">{value ?? "–"}</Typography>
          <Typography color="text.secondary">{label}</Typography>
        </CardContent>
      </CardActionArea>
    </Card>
  );
}

export default function AttentionSection() {
  const can = useAuthStore((s) => s.hasPermission);
  const stock = can("INV_VIEW"), approvals = can("APPROVAL_VIEW"), ncr = can("REPORT_VIEW") && can("QC_VIEW");
  const lots = useQuery({ queryKey: ["home", "lot-attention"], queryFn: homeApi.lotAttention, enabled: stock });
  const waiting = useQuery({ queryKey: ["home", "approvals"], queryFn: homeApi.approvalsWaiting, enabled: approvals });
  const ncrs = useQuery({ queryKey: ["home", "ncrs"], queryFn: homeApi.openNcrs, enabled: ncr });
  if (!stock && !approvals && !ncr) return null;

  return (
    <Box sx={{ mb: 2 }}>
      <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr 1fr", md: "repeat(4, 1fr)" } }}>
        {stock && <Tile to="/lots" label="Quarantined lots" value={lots.data?.quarantined} />}
        {stock && <Tile to="/lots" label="Expiring in 14 days" value={lots.data?.expiringSoon} />}
        {approvals && <Tile to="/approvals" label="Approvals waiting" value={waiting.data} />}
        {ncr && <Tile to="/quality/ncr" label="Open NCRs" value={ncrs.data} />}
      </Box>
      {(lots.data?.lots.length ?? 0) > 0 && (
        <Card sx={{ mt: 2 }}>
          {lots.data!.lots.map((l) => (
            <Box key={l.id} sx={{ display: "flex", alignItems: "center", gap: 2, px: 2, py: 1.25, borderTop: 1, borderColor: "divider", "&:first-of-type": { borderTop: 0 } }}>
              <Link component={RouterLink} to={`/lots/${l.id}`}>{l.lotNo}</Link>
              <Typography noWrap sx={{ mr: "auto" }}>{l.itemCode}</Typography>
              {l.expiresAt && <Typography variant="body2" color="text.secondary" noWrap>expires {l.expiresAt.slice(0, 10)}</Typography>}
              <Chip size="small" label={words(l.status)} color={lotStatusColor(l.status)} />
            </Box>
          ))}
        </Card>
      )}
    </Box>
  );
}
