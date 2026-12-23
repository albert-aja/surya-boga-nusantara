import { useState } from "react";
import { Link as RouterLink } from "react-router-dom";
import { Alert, Box, Chip, Link, Stack, ToggleButton, ToggleButtonGroup, Typography } from "@mui/material";
import { useLotGraph } from "./hooks";
import { lotStatusColor } from "./statusColor";
import { buildTree, type TreeNode } from "./traceTree";

/** The backend's default trace depth (TraceController.DEFAULT_DEPTH). */
const DEPTH = 5;

function Line({ node, depth, root }: { node: TreeNode; depth: number; root: boolean }) {
  return (
    <>
      <Stack direction="row" spacing={1} sx={{ alignItems: "center", pl: depth * 3, py: 0.5 }}>
        {root ? <Typography sx={{ fontWeight: 600 }}>{node.lotNo}</Typography>
          : <Link component={RouterLink} to={`/lots/${node.lotId}`}>{node.lotNo}</Link>}
        {node.status && <Chip size="small" label={node.status} color={lotStatusColor(node.status)} />}
        {node.woNo && <Typography variant="body2" color="text.secondary">via {node.woNo}</Typography>}
        {node.possible && <Chip size="small" variant="outlined" color="warning" label="possible link" />}
        {node.pallets.length > 0 && (
          <Typography variant="body2" color="text.secondary">pallets {node.pallets.join(", ")}</Typography>
        )}
        {node.repeat && <Typography variant="body2" color="text.secondary">(already above)</Typography>}
      </Stack>
      {node.children.map((c, i) => <Line key={`${c.lotId}-${i}`} node={c} depth={depth + 1} root={false} />)}
    </>
  );
}

export default function LotTraceTab({ lotId, lotNo }: { lotId: string; lotNo: string }) {
  const [direction, setDirection] = useState<"FORWARD" | "BACKWARD">("BACKWARD");
  const graph = useLotGraph(lotId, direction);

  const tree = graph.data ? buildTree(graph.data, lotId, direction) : null;
  if (tree && tree.lotNo === lotId) tree.lotNo = lotNo;
  const empty = tree !== null && tree.children.length === 0;

  return (
    <Box>
      <ToggleButtonGroup exclusive size="small" value={direction} onChange={(_, v) => v && setDirection(v)} sx={{ mb: 2 }}>
        <ToggleButton value="BACKWARD">Made from</ToggleButton>
        <ToggleButton value="FORWARD">Used in</ToggleButton>
      </ToggleButtonGroup>
      {graph.isError && <Alert severity="error" sx={{ mb: 2 }}>Could not load the trace</Alert>}
      {graph.data?.truncated && (
        <Alert severity="info" sx={{ mb: 2 }}>Graph cut at depth {DEPTH} — open the far lot to go further</Alert>
      )}
      {tree && <Line node={tree} depth={0} root />}
      {empty && (
        <Typography variant="body2" color="text.secondary" sx={{ pt: 1 }}>
          {direction === "BACKWARD" ? "Made from no other lot" : "Not used in any other lot"}
        </Typography>
      )}
    </Box>
  );
}
