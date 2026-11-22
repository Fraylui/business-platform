"use client";

import { Pencil } from "lucide-react";
import { useEffect, useState } from "react";
import { FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { formatDate } from "@/domain/inventory";
import { api, errorMessage, type CustomField, type FieldEntity, type RecordFields as Loaded } from "@/lib/api";

/** How a saved value reads on a card. */
function shown(field: CustomField, value: string | undefined): string {
  if (!value) return "—";
  if (field.type === "YES_NO") return value === "true" ? "Sí" : "No";
  if (field.type === "DATE") return formatDate(value);
  return value;
}

/**
 * The business's own data for one product or customer: read on the card, edited in place by whoever may edit the
 * record. Shows nothing when the business has no fields of this kind.
 */
export function RecordFields({ businessId, entity, recordId, canEdit }: { businessId: string; entity: FieldEntity; recordId: string; canEdit: boolean }) {
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const [draft, setDraft] = useState<Record<string, string> | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let active = true;
    api.recordFields(businessId, entity, recordId).then(
      (fields) => active && setLoaded(fields),
      () => active && setLoaded({ fields: [], values: {} }),
    );
    return () => {
      active = false;
    };
  }, [businessId, entity, recordId]);

  if (!loaded || loaded.fields.length === 0) return null;

  const save = async () => {
    if (!draft) return;
    setBusy(true);
    setProblem(null);
    try {
      setLoaded(await api.saveRecordFields(businessId, entity, recordId, draft));
      setDraft(null);
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section aria-label="Datos propios">
      <div className="flex items-center justify-between">
        <h3 className="text-sm font-semibold text-ink-soft">Datos propios</h3>
        {canEdit && !draft && (
          <button type="button" onClick={() => setDraft({ ...loaded.values })} className="inline-flex h-9 items-center gap-1.5 rounded-lg px-2 text-sm font-semibold text-notebook">
            <Pencil className="size-3.5" aria-hidden />
            Cambiar
          </button>
        )}
      </div>
      {!draft ? (
        <dl className="mt-1 divide-y divide-rule-soft border-y border-rule-soft">
          {loaded.fields.map((field) => (
            <div key={field.id} className="flex items-baseline justify-between gap-3 py-2">
              <dt className="text-ink-soft">{field.label}</dt>
              <dd className="text-right font-semibold">{shown(field, loaded.values[field.id])}</dd>
            </div>
          ))}
        </dl>
      ) : (
        <form
          className="mt-2 space-y-3"
          onSubmit={(event) => {
            event.preventDefault();
            void save();
          }}
        >
          {loaded.fields.map((field) => (
            <FieldInput key={field.id} field={field} value={draft[field.id] ?? ""} onChange={(value) => setDraft({ ...draft, [field.id]: value })} />
          ))}
          <FormProblem message={problem} />
          <div className="flex gap-2">
            <PrimaryButton busy={busy} busyLabel="Guardando…">
              Guardar
            </PrimaryButton>
            <button type="button" onClick={() => setDraft(null)} className="h-12 rounded-xl px-4 font-semibold text-ink-soft">
              Cancelar
            </button>
          </div>
        </form>
      )}
    </section>
  );
}

function FieldInput({ field, value, onChange }: { field: CustomField; value: string; onChange: (value: string) => void }) {
  const label = field.required ? field.label : `${field.label} (opcional)`;
  if (field.type === "CHOICE" || field.type === "YES_NO") {
    const options = field.type === "YES_NO" ? [{ value: "true", label: "Sí" }, { value: "false", label: "No" }] : field.options.map((option) => ({ value: option, label: option }));
    return (
      <fieldset>
        <legend className="text-sm font-semibold">{label}</legend>
        <div className="mt-1.5 flex flex-wrap gap-2">
          {options.map((option) => (
            <button
              key={option.value}
              type="button"
              aria-pressed={value === option.value}
              onClick={() => onChange(value === option.value && !field.required ? "" : option.value)}
              className={`h-10 rounded-lg border px-3 text-sm font-semibold ${value === option.value ? "border-ink bg-ink text-counter" : "border-rule hover:border-rule-strong"}`}
            >
              {option.label}
            </button>
          ))}
        </div>
      </fieldset>
    );
  }
  return (
    <TextField
      label={label}
      value={value}
      onChange={(event) => onChange(event.target.value)}
      type={field.type === "DATE" ? "date" : "text"}
      inputMode={field.type === "NUMBER" ? "decimal" : undefined}
      maxLength={field.type === "TEXT" ? 200 : 20}
      autoComplete="off"
    />
  );
}
