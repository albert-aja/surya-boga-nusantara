import { useId, useState, type ReactNode } from "react";
import { Box, Button, Card, CardContent, Skeleton, Table, TableBody, TableCell, TableHead, TableRow, Typography } from "@mui/material";

interface Props {
  title: string;
  note?: ReactNode;
  controls?: ReactNode;
  loading: boolean;
  failed: boolean;
  /** Shown instead of the chart when there are no rows. */
  empty: string;
  columns: string[];
  rows: (string | number)[][];
  children: ReactNode;
}

/** A chart with its title, loading, empty and error states, and the same numbers as a table. */
export default function ChartCard({ title, note, controls, loading, failed, empty, columns, rows, children }: Props) {
  const [asTable, setAsTable] = useState(false);
  const titleId = useId();
  const has = !loading && !failed && rows.length > 0;
  return (
    <Card component="section" aria-labelledby={titleId} sx={{ height: "100%" }}>
      <CardContent>
        <Box sx={{ display: "flex", alignItems: "center", flexWrap: "wrap", gap: 1, mb: 1 }}>
          <Typography id={titleId} variant="h6" component="h2" sx={{ mr: "auto" }}>{title}</Typography>
          {controls}
          {has && <Button size="small" onClick={() => setAsTable(!asTable)}>{asTable ? "Show chart" : "Show table"}</Button>}
        </Box>
        {loading && <Skeleton variant="rounded" height={220} />}
        {failed && <Typography color="error">Could not load this chart</Typography>}
        {!loading && !failed && rows.length === 0 && <Typography color="text.secondary">{empty}</Typography>}
        {has && !asTable && children}
        {has && asTable && (
          <Box sx={{ maxHeight: 260, overflow: "auto" }}>
            <Table size="small" stickyHeader>
              <TableHead>
                <TableRow>{columns.map((c) => <TableCell key={c}>{c}</TableCell>)}</TableRow>
              </TableHead>
              <TableBody>
                {rows.map((r, i) => (
                  <TableRow key={i} aria-label={r.join(" ")}>{r.map((v, j) => <TableCell key={j}>{v}</TableCell>)}</TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        )}
        {note && <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>{note}</Typography>}
      </CardContent>
    </Card>
  );
}
