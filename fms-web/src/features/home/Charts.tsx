import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { MenuItem, TextField, ToggleButton, ToggleButtonGroup } from "@mui/material";
import { useTheme } from "@mui/material/styles";
import { BarChart } from "@mui/x-charts/BarChart";
import { LineChart } from "@mui/x-charts/LineChart";
import ChartCard from "./ChartCard";
import { homeApi } from "./api";

const HEIGHT = 240;

/** One series colour per theme, grey for the plan (design: "Visual language"). */
function useSeriesColors() {
  const theme = useTheme();
  return { series: theme.palette.mode === "dark" ? "#6ea8e8" : "#1f5a96", plan: theme.palette.text.secondary };
}

/** Every calendar day of an inclusive ISO date range. */
function daysBetween(from: string, to: string): string[] {
  const days: string[] = [];
  for (const d = new Date(`${from}T00:00:00Z`); d.toISOString().slice(0, 10) <= to; d.setUTCDate(d.getUTCDate() + 1)) {
    days.push(d.toISOString().slice(0, 10));
  }
  return days;
}

export function OutputChart() {
  const colors = useSeriesColors();
  const [chosen, setChosen] = useState<string | null>(null);
  const q = useQuery({ queryKey: ["home", "output-plan"], queryFn: homeApi.outputPlan });
  // Units cannot be added together, so one unit is charted at a time.
  const units = [...new Set((q.data?.rows ?? []).map((r) => r.uom))].sort();
  const uom = chosen && units.includes(chosen) ? chosen : units[0];
  const rows = !q.data || !uom ? [] : daysBetween(q.data.from, q.data.to).map((date) => {
    const row = q.data.rows.find((r) => r.date === date && r.uom === uom);
    return { date, planned: row?.planned ?? 0, actual: row?.actual ?? 0 };
  });
  return (
    <ChartCard
      title="Output against plan"
      note={uom && `In ${uom}. Plan is the quantity of work orders due that day.`}
      controls={units.length > 1 && (
        <ToggleButtonGroup size="small" exclusive value={uom} onChange={(_, v: string | null) => v && setChosen(v)} aria-label="Unit">
          {units.map((u) => <ToggleButton key={u} value={u}>{u}</ToggleButton>)}
        </ToggleButtonGroup>
      )}
      loading={q.isLoading}
      failed={q.isError}
      empty="Nothing due or made in the last 7 days"
      columns={["Day", "Plan", "Actual"]}
      rows={rows.map((r) => [r.date, r.planned, r.actual])}
    >
      <BarChart
        height={HEIGHT}
        xAxis={[{ scaleType: "band", data: rows.map((r) => r.date.slice(5)) }]}
        series={[
          { data: rows.map((r) => r.planned), label: "Plan", color: colors.plan },
          { data: rows.map((r) => r.actual), label: "Actual", color: colors.series },
        ]}
        borderRadius={4}
      />
    </ChartCard>
  );
}

export function OeeChart() {
  const colors = useSeriesColors();
  const to = new Date().toISOString().slice(0, 10);
  const from = new Date(Date.now() - 6 * 86_400_000).toISOString().slice(0, 10);
  const q = useQuery({ queryKey: ["home", "oee", from, to], queryFn: () => homeApi.oee(from, to) });
  const all = q.data?.workstations ?? [];
  const lines = all.filter((w) => w.oeePct !== null).sort((a, b) => b.oeePct! - a.oeePct!);
  const missing = all.length - lines.length;
  return (
    <ChartCard
      title="OEE by line"
      note={`Last 7 days.${missing > 0 ? ` ${missing} ${missing === 1 ? "line" : "lines"} without enough data.` : ""}`}
      loading={q.isLoading}
      failed={q.isError}
      empty="No line has enough data in the last 7 days"
      columns={["Line", "OEE %"]}
      rows={lines.map((w) => [w.workstationName, w.oeePct!])}
    >
      <BarChart
        height={HEIGHT}
        layout="horizontal"
        yAxis={[{ scaleType: "band", data: lines.map((w) => w.workstationName), width: 110 }]}
        xAxis={[{ min: 0, max: 100 }]}
        series={[{ data: lines.map((w) => w.oeePct!), label: "OEE %", color: colors.series }]}
        borderRadius={4}
        hideLegend
      />
    </ChartCard>
  );
}

export function DowntimeChart() {
  const colors = useSeriesColors();
  const q = useQuery({ queryKey: ["home", "downtime-causes"], queryFn: homeApi.downtimeCauses });
  const causes = q.data ?? [];
  const names = causes.map((c) => (c.planned ? `${c.name} (planned)` : c.name));
  return (
    <ChartCard
      title="Downtime by cause"
      note="Minutes, last 7 days."
      loading={q.isLoading}
      failed={q.isError}
      empty="No downtime in the last 7 days"
      columns={["Cause", "Minutes"]}
      rows={causes.map((c, i) => [names[i], c.minutes])}
    >
      <BarChart
        height={HEIGHT}
        layout="horizontal"
        yAxis={[{ scaleType: "band", data: names, width: 180 }]}
        series={[{ data: causes.map((c) => c.minutes), label: "Minutes", color: colors.series }]}
        borderRadius={4}
        hideLegend
      />
    </ChartCard>
  );
}

export function ColdRoomChart() {
  const colors = useSeriesColors();
  const [chosen, setChosen] = useState("");
  const warehouses = useQuery({ queryKey: ["home", "warehouses"], queryFn: homeApi.warehouses });
  const list = warehouses.data ?? [];
  const room = list.find((w) => w.id === chosen) ?? list.find((w) => /cold|chill|freez/i.test(`${w.type} ${w.name}`)) ?? list[0];
  const q = useQuery({
    queryKey: ["home", "readings", room?.id],
    queryFn: () => homeApi.readings(room!.id, room!.factoryId, new Date(Date.now() - 86_400_000).toISOString(), new Date().toISOString()),
    enabled: !!room,
  });
  const readings = [...(q.data?.readings ?? [])].sort((a, b) => a.measuredAt.localeCompare(b.measuredAt));
  const time = (iso: string) => new Date(iso).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
  return (
    <ChartCard
      title="Cold room temperature"
      note={q.data?.truncated ? "Last 24 hours, °C. Too many readings to show them all." : "Last 24 hours, °C."}
      controls={room && (
        <TextField select size="small" value={room.id} onChange={(e) => setChosen(e.target.value)} sx={{ minWidth: 150 }}>
          {list.map((w) => <MenuItem key={w.id} value={w.id}>{w.name}</MenuItem>)}
        </TextField>
      )}
      loading={warehouses.isLoading || q.isLoading}
      failed={warehouses.isError || q.isError}
      empty="No readings in the last 24 hours"
      columns={["Time", "°C"]}
      rows={readings.map((r) => [time(r.measuredAt), r.tempC])}
    >
      <LineChart
        height={HEIGHT}
        xAxis={[{ scaleType: "time", data: readings.map((r) => new Date(r.measuredAt)) }]}
        series={[{ data: readings.map((r) => r.tempC), label: "°C", color: colors.series, showMark: false, curve: "linear" }]}
        hideLegend
      />
    </ChartCard>
  );
}
