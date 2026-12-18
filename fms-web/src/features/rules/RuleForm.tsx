import AddIcon from "@mui/icons-material/Add";
import DeleteIcon from "@mui/icons-material/Delete";
import { Alert, Box, Button, Checkbox, FormControlLabel, FormHelperText, IconButton, Stack, TextField, Typography } from "@mui/material";
import { useState } from "react";
import { useFieldArray, useForm, type Control, type FieldErrors, type UseFormRegister } from "react-hook-form";
import { humanize } from "./humanize";
import { mapServerError } from "./serverError";
import type { InputField, ParamField } from "./types";

/** One field as the form handles it, from either catalog. */
interface Spec {
  key: string;
  kind: "NUMBER" | "INTEGER" | "TEXT" | "BOOLEAN" | "DATETIME" | "GROUP" | "LIST";
  required: boolean;
  bound: "NONE" | "POSITIVE" | "NON_NEGATIVE";
  max: number | null;
  whole: boolean;
  children: Spec[];
  /** A PAIR_LIST param shown as rows of two tags and sent as [from, to] lists. */
  pair: boolean;
}

type Values = Record<string, unknown>;

const TAG = (key: string): Spec => ({ key, kind: "TEXT", required: true, bound: "NONE", max: null, whole: false, children: [], pair: false });

function toSpec(f: InputField | ParamField): Spec {
  if ("bound" in f) {
    if (f.type === "PAIR_LIST") {
      return { key: f.key, kind: "GROUP", required: f.required, bound: "NONE", max: null, whole: false, children: [TAG("fromTag"), TAG("toTag")], pair: true };
    }
    return { key: f.key, kind: f.type, required: f.required, bound: f.bound, max: f.max ?? null, whole: f.wholeNumber, children: [], pair: false };
  }
  return { key: f.key, kind: f.type, required: f.required, bound: "NONE", max: null, whole: false, children: f.fields.map(toSpec), pair: false };
}


const NUMBER_RE = /^-?\d+(\.\d+)?$/;

function checkValue(spec: Spec, raw: unknown): true | string {
  const v = typeof raw === "string" ? raw.trim() : raw;
  if (spec.kind === "BOOLEAN") return true;
  if (v === "" || v === undefined || v === null) return spec.required ? "Required" : true;
  if (spec.kind === "LIST") {
    return spec.required && String(v).split(",").every((s) => s.trim() === "") ? "Required" : true;
  }
  if (spec.kind === "DATETIME") return Number.isNaN(new Date(String(v)).getTime()) ? "Not a valid time" : true;
  if (spec.kind !== "NUMBER" && spec.kind !== "INTEGER") return true;
  const s = String(v);
  if (s.includes(",")) return "Use a dot for decimals";
  if (!NUMBER_RE.test(s)) return "Must be a number";
  const n = Number(s);
  if ((spec.kind === "INTEGER" || spec.whole) && !Number.isInteger(n)) return "Must be a whole number";
  if (spec.bound === "POSITIVE" && n <= 0) return "Must be above 0";
  if (spec.bound === "NON_NEGATIVE" && n < 0) return "Must be 0 or more";
  if (spec.max !== null && n > spec.max) return `Must be at most ${spec.max}`;
  return true;
}

/** Turns form strings into the JSON the backend takes; empty optional fields are left out. */
function toPayload(specs: Spec[], values: Values): Values {
  const out: Values = {};
  for (const spec of specs) {
    const raw = values[spec.key];
    if (spec.kind === "GROUP") {
      const rows = (raw as Values[] | undefined) ?? [];
      if (rows.length > 0 || spec.required) {
        out[spec.key] = spec.pair
          ? rows.map((row) => [String(row.fromTag).trim(), String(row.toTag).trim()])
          : rows.map((row) => toPayload(spec.children, row));
      }
      continue;
    }
    if (spec.kind === "BOOLEAN") {
      out[spec.key] = Boolean(raw);
      continue;
    }
    const s = typeof raw === "string" ? raw.trim() : "";
    if (s === "") continue;
    if (spec.kind === "NUMBER" || spec.kind === "INTEGER") out[spec.key] = Number(s);
    else if (spec.kind === "DATETIME") out[spec.key] = new Date(s).toISOString();
    else if (spec.kind === "LIST") out[spec.key] = s.split(",").map((x) => x.trim()).filter((x) => x !== "");
    else out[spec.key] = s;
  }
  return out;
}

function emptyRow(children: Spec[]): Values {
  return Object.fromEntries(children.map((c) => [c.key, c.kind === "BOOLEAN" ? false : ""]));
}

function initialValues(specs: Spec[], given: Values | undefined): Values {
  const out: Values = {};
  for (const spec of specs) {
    const g = given?.[spec.key];
    if (spec.kind === "GROUP") {
      out[spec.key] = Array.isArray(g) && spec.pair
        ? g.map((p: unknown[]) => ({ fromTag: String(p[0] ?? ""), toTag: String(p[1] ?? "") }))
        : Array.isArray(g)
        ? g.map((row: Values) => ({ ...emptyRow(spec.children), ...Object.fromEntries(Object.entries(row).map(([k, v]) => [k, typeof v === "boolean" ? v : String(v)])) }))
        : spec.required ? [emptyRow(spec.children)] : [];
    } else if (spec.kind === "BOOLEAN") {
      out[spec.key] = Boolean(g);
    } else {
      out[spec.key] = g === undefined || g === null ? "" : Array.isArray(g) ? g.join(", ") : String(g);
    }
  }
  return out;
}

function errorAt(errors: FieldErrors<Values>, path: string): string | undefined {
  let node: unknown = errors;
  for (const part of path.split(".")) node = (node as Record<string, unknown> | undefined)?.[part];
  return (node as { message?: string } | undefined)?.message;
}

function ScalarField({ spec, name, register, errors }: { spec: Spec; name: string; register: UseFormRegister<Values>; errors: FieldErrors<Values> }) {
  const label = humanize(spec.key);
  if (spec.kind === "BOOLEAN") {
    return <FormControlLabel control={<Checkbox {...register(name)} />} label={label} />;
  }
  const error = errorAt(errors, name);
  return (
    <TextField
      {...register(name, { validate: (v) => checkValue(spec, v) })}
      label={label}
      required={spec.required}
      size="small"
      type={spec.kind === "DATETIME" ? "datetime-local" : "text"}
      slotProps={{
        inputLabel: spec.kind === "DATETIME" ? { shrink: true } : undefined,
        htmlInput: { inputMode: spec.kind === "NUMBER" ? "decimal" : spec.kind === "INTEGER" ? "numeric" : undefined },
      }}
      helperText={error ?? (spec.kind === "LIST" ? "Separate values with commas" : undefined)}
      error={Boolean(error)}
    />
  );
}

function GroupField({ spec, control, register, errors }: { spec: Spec; control: Control<Values>; register: UseFormRegister<Values>; errors: FieldErrors<Values> }) {
  const { fields, append, remove } = useFieldArray({
    control,
    name: spec.key as never,
    rules: { validate: (rows: unknown[]) => !spec.required || rows.length > 0 || "Add at least one row" },
  });
  const rootError = (errors[spec.key] as { root?: { message?: string } } | undefined)?.root?.message;
  return (
    <Box>
      <Typography variant="subtitle2" gutterBottom>{humanize(spec.key)}{spec.required ? " *" : ""}</Typography>
      <Stack spacing={1}>
        {fields.map((row, i) => (
          <Stack key={row.id} direction="row" spacing={1} sx={{ alignItems: "flex-start" }}>
            {spec.children.map((c) => (
              <ScalarField key={c.key} spec={c} name={`${spec.key}.${i}.${c.key}`} register={register} errors={errors} />
            ))}
            <IconButton aria-label={`Remove row ${i + 1}`} onClick={() => remove(i)}>
              <DeleteIcon />
            </IconButton>
          </Stack>
        ))}
      </Stack>
      <Button size="small" startIcon={<AddIcon />} onClick={() => append(emptyRow(spec.children) as never)}>Add row</Button>
      {rootError && <FormHelperText error>{rootError}</FormHelperText>}
    </Box>
  );
}

/** A form drawn from catalog fields. It checks shapes and bounds only; the backend decides the rule's result. */
export function RuleForm({
  fields,
  onSubmit,
  submitLabel = "Run check",
  defaultValues,
}: {
  fields: InputField[] | ParamField[];
  onSubmit: (values: Record<string, unknown>) => Promise<unknown>;
  submitLabel?: string;
  defaultValues?: Record<string, unknown>;
}) {
  const specs = (fields as (InputField | ParamField)[]).map(toSpec);
  const { register, control, handleSubmit, setError, formState } = useForm<Values>({ defaultValues: initialValues(specs, defaultValues) });
  const [formError, setFormError] = useState<string | null>(null);

  const submit = handleSubmit(async (values) => {
    setFormError(null);
    try {
      await onSubmit(toPayload(specs, values));
    } catch (e) {
      const message = (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? "The check could not be run";
      const mapped = mapServerError(message, specs.map((s) => s.key));
      if (mapped.field) setError(mapped.field, { type: "server", message: mapped.message });
      else setFormError(mapped.message);
    }
  });

  return (
    <Box component="form" noValidate onSubmit={submit}>
      <Stack spacing={2}>
        {formError && <Alert severity="error">{formError}</Alert>}
        {specs.map((spec) =>
          spec.kind === "GROUP"
            ? <GroupField key={spec.key} spec={spec} control={control} register={register} errors={formState.errors} />
            : <ScalarField key={spec.key} spec={spec} name={spec.key} register={register} errors={formState.errors} />,
        )}
        <Box>
          <Button type="submit" variant="contained" disabled={formState.isSubmitting}>{submitLabel}</Button>
        </Box>
      </Stack>
    </Box>
  );
}
