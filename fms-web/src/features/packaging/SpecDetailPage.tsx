import { useState } from "react";
import { Link as RouterLink, useNavigate, useParams } from "react-router-dom";
import { Alert, Box, Button, Chip, Link, Stack, Typography } from "@mui/material";
import PageSkeleton from "../../components/PageSkeleton";
import { useAuthStore } from "../../store/authStore";
import DecisionDialog from "./DecisionDialog";
import { useSpec, useSpecAction, useSpecs, useSpecVersion, type SpecAction } from "./hooks";
import SpecEditorDialog from "./SpecEditorDialog";
import SpecProofPanel from "./SpecProofPanel";
import { marketLabel } from "./specForm";
import { useQuery } from "@tanstack/react-query";
import { itemsApi } from "../items/api";
import { specStatusColor, specStatusLabel } from "./statusColor";
import type { SpecSummary } from "./types";

const httpStatus = (e: unknown) => (e as { response?: { status?: number } } | null)?.response?.status;
const messageOf = (e: unknown) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? "The action failed";

type Decision = "approve" | "reject" | "retire" | null;
const DECISIONS = {
  approve: { title: "Approve version", confirmLabel: "Confirm approve", requireNote: false, danger: false, hint: "Approving freezes this version and supersedes the current one." },
  reject: { title: "Reject version", confirmLabel: "Confirm reject", requireNote: true, danger: true, hint: undefined },
  retire: { title: "Retire version", confirmLabel: "Confirm retire", requireNote: false, danger: true, hint: "This pack has no approved spec until a new version is approved." },
} as const;

/** The PACKAGING item this spec is printed on. */
function PrintedPackaging({ itemId }: { itemId: string }) {
  const items = useQuery({ queryKey: ["items", { kind: "PACKAGING" }], queryFn: () => itemsApi.list({ kind: "PACKAGING" }) });
  const item = items.data?.find((i) => i.id === itemId);
  return item ? <Typography color="text.secondary" gutterBottom>Printed packaging: {item.code} – {item.name}</Typography> : null;
}

/** The same product in other markets, and the same brand and flavor in other pack sizes: each is its own spec. */
function Siblings({ spec }: { spec: SpecSummary }) {
  const markets = useSpecs({ itemId: spec.itemId });
  const sizes = useSpecs({ brand: spec.brand, flavorCode: spec.flavorCode, market: spec.market });
  const others = (markets.data ?? []).filter((s) => s.id !== spec.id);
  const otherSizes = (sizes.data ?? []).filter((s) => s.id !== spec.id && s.itemId !== spec.itemId);
  const links = (label: string, list: SpecSummary[], text: (s: SpecSummary) => string) => list.length > 0 && (
    <Stack direction="row" spacing={1}>
      <Typography variant="body2" color="text.secondary">{label}</Typography>
      {list.map((s) => <Link key={s.id} variant="body2" component={RouterLink} to={`/packaging/specs/${s.id}`}>{text(s)}</Link>)}
    </Stack>
  );
  return (
    <Stack direction="row" spacing={3} sx={{ mb: 2, flexWrap: "wrap" }}>
      {links("Other markets:", others, (s) => marketLabel(s.market))}
      {links("Other sizes:", otherSizes, (s) => s.sizeCode)}
    </Stack>
  );
}

export default function SpecDetailPage() {
  const { id = "" } = useParams();
  // Keyed: a sibling link must not carry the picked version or an open dialog to another spec.
  return <Spec key={id} id={id} />;
}

function Spec({ id }: { id: string }) {
  const navigate = useNavigate();
  const spec = useSpec(id);
  const me = useAuthStore((s) => s.profile?.id);
  const canManage = useAuthStore((s) => s.hasOrgWide("PACKAGING_MANAGE"));
  const canApprove = useAuthStore((s) => s.hasOrgWide("PACKAGING_APPROVE"));

  const [picked, setPicked] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [decision, setDecision] = useState<Decision>(null);
  const [editor, setEditor] = useState<"edit" | "newVersion" | null>(null);

  const versions = [...(spec.data?.versions ?? [])].sort((a, b) => b.versionNo - a.versionNo);
  const shownNo = picked ?? spec.data?.summary.currentVersionNo ?? versions[0]?.versionNo ?? null;
  const version = useSpecVersion(id, shownNo);
  const act = useSpecAction(id, shownNo ?? 0);

  if (spec.isLoading) return <PageSkeleton />;
  if (spec.isError || !spec.data) {
    return (
      <Box>
        <Alert severity="warning">{httpStatus(spec.error) === 404 ? "Packaging spec not found." : "Could not load the packaging spec."}</Alert>
        <Link component={RouterLink} to="/packaging/specs">Back to packaging specs</Link>
      </Box>
    );
  }
  const s = spec.data.summary;
  const v = version.data;
  const isAuthor = !!v && me === v.createdBy;
  const canEdit = canManage && isAuthor && v?.status === "DRAFT";
  const canDecide = !!v && canApprove && v.status === "IN_REVIEW" && me !== v.submittedBy;
  const hasOpen = versions.some((x) => x.status === "DRAFT" || x.status === "IN_REVIEW");
  const wasApproved = !!v && !!v.approvedBy && !!v.decidedAt && ["ACTIVE", "SUPERSEDED", "RETIRED"].includes(v.status);

  const run = async (action: SpecAction) => {
    setError(null);
    try {
      await act.mutateAsync(action);
      return true;
    } catch (e) {
      setError(messageOf(e));
      return false;
    }
  };

  const discard = async () => {
    if (await run({ kind: "discard" })) {
      if (versions.length === 1) void navigate("/packaging/specs");
      else setPicked(null);
    }
  };

  const decide = async (note: string) => {
    const action: SpecAction = decision === "reject" ? { kind: "reject", note } : { kind: decision === "retire" ? "retire" : "approve", note: note || undefined };
    // A failed decision closes the dialog too: the message is on the page.
    await run(action);
    return true;
  };

  return (
    <Box>
      <Link component={RouterLink} to="/packaging/specs">← Packaging specs</Link>
      <Stack direction="row" sx={{ alignItems: "center", justifyContent: "space-between", mt: 1, mb: 1 }}>
        <Typography variant="h5">{s.itemCode} – {s.itemName}</Typography>
        {canManage && !hasOpen && v && <Button variant="outlined" onClick={() => setEditor("newVersion")}>New version</Button>}
      </Stack>
      <Typography color="text.secondary" gutterBottom>{marketLabel(s.market)} · {s.brand} · {s.flavorCode} · {s.sizeCode}</Typography>
      {s.packagingItemId && <PrintedPackaging itemId={s.packagingItemId} />}
      <Siblings spec={s} />

      <Stack direction="row" spacing={1} sx={{ mb: 2, flexWrap: "wrap" }}>
        {versions.map((x) => (
          <Chip key={x.versionNo} clickable variant={x.versionNo === shownNo ? "filled" : "outlined"} color={specStatusColor(x.status)}
            label={`v${x.versionNo} ${specStatusLabel(x.status)}`} onClick={() => { setPicked(x.versionNo); setError(null); }} />
        ))}
      </Stack>

      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {version.isLoading && <PageSkeleton />}
      {version.isError && (
        <Alert severity="error" action={<Button color="inherit" onClick={() => void version.refetch()}>Retry</Button>}>Could not load this version.</Alert>
      )}
      {v && (
        <>
          <Stack direction="row" sx={{ alignItems: "center", justifyContent: "space-between", mb: 1, flexWrap: "wrap" }}>
            <Typography color="text.secondary">
              Version {v.versionNo}, effective from {v.effectiveFrom}{v.sample ? " · sample data" : ""}
              {wasApproved ? ` · approved on ${v.decidedAt!.slice(0, 10)}` : ""}
            </Typography>
            <Stack direction="row" spacing={1}>
              {canEdit && <Button variant="contained" onClick={() => void run({ kind: "submit" })}>Submit for review</Button>}
              {canEdit && <Button variant="outlined" onClick={() => setEditor("edit")}>Edit draft</Button>}
              {canEdit && <Button color="error" onClick={() => void discard()}>Discard draft</Button>}
              {canDecide && <Button variant="contained" onClick={() => setDecision("approve")}>Approve</Button>}
              {canDecide && <Button color="error" variant="outlined" onClick={() => setDecision("reject")}>Reject</Button>}
              {canApprove && v.status === "ACTIVE" && <Button color="error" variant="outlined" onClick={() => setDecision("retire")}>Retire</Button>}
            </Stack>
          </Stack>
          {v.decisionNote && <Typography color="text.secondary" gutterBottom>Decision note: {v.decisionNote}</Typography>}
          <SpecProofPanel specId={id} versionNo={v.versionNo} />
        </>
      )}

      {decision && <DecisionDialog open {...DECISIONS[decision]} onClose={() => setDecision(null)} onConfirm={decide} />}
      {v && editor === "edit" && <SpecEditorDialog open mode="edit" specId={id} market={s.market} version={v} onClose={() => setEditor(null)} />}
      {v && editor === "newVersion" && (
        <SpecEditorDialog open mode="newVersion" specId={id} market={s.market} from={v} onSaved={setPicked} onClose={() => setEditor(null)} />
      )}
    </Box>
  );
}
