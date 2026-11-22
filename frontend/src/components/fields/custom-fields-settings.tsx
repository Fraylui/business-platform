"use client";

import { Archive, ArchiveRestore } from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import { Chips, FormProblem, TextField } from "@/components/inventory/controls";
import { Loading } from "@/components/ui/page";
import { api, errorMessage, type CustomField, type CustomFieldRequest, type FieldEntity } from "@/lib/api";

type FieldType = CustomFieldRequest["type"];

const TYPES: { value: FieldType; label: string }[] = [
  { value: "TEXT", label: "Texto" },
  { value: "NUMBER", label: "Número" },
  { value: "DATE", label: "Fecha" },
  { value: "CHOICE", label: "Lista" },
  { value: "YES_NO", label: "Sí o no" },
];
const typeName = (type: FieldType) => TYPES.find((item) => item.value === type)?.label ?? type;

/** Where a business names the extra data it keeps about its products and customers. */
export function CustomFieldsSettings({ businessId }: { businessId: string }) {
  const [entity, setEntity] = useState<FieldEntity>("products");
  return (
    <div className="space-y-4">
      <Chips
        legend="Para"
        value={entity}
        onChange={setEntity}
        options={[
          { value: "products", label: "Productos" },
          { value: "customers", label: "Clientes" },
        ]}
      />
      <FieldList key={entity} businessId={businessId} entity={entity} />
    </div>
  );
}

function FieldList({ businessId, entity }: { businessId: string; entity: FieldEntity }) {
  const [fields, setFields] = useState<CustomField[] | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [label, setLabel] = useState("");
  const [type, setType] = useState<FieldType>("TEXT");
  const [options, setOptions] = useState("");
  const [required, setRequired] = useState(false);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let active = true;
    api.customFields(businessId, entity).then(
      (list) => active && setFields(list),
      (reason: unknown) => active && setProblem(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, entity]);

  const act = async (work: () => Promise<CustomField[]>) => {
    setBusy(true);
    setProblem(null);
    try {
      setFields(await work());
      return true;
    } catch (reason) {
      setProblem(errorMessage(reason));
      return false;
    } finally {
      setBusy(false);
    }
  };

  const add = async (event: FormEvent) => {
    event.preventDefault();
    const request: CustomFieldRequest = { label: label.trim(), type, required, options: type === "CHOICE" ? options.split(/[,\n]/).map((item) => item.trim()).filter(Boolean) : [] };
    if (await act(() => api.addCustomField(businessId, entity, request))) {
      setLabel("");
      setOptions("");
      setRequired(false);
    }
  };

  if (fields === null) return problem ? <FormProblem message={problem} /> : <Loading shape="block" />;
  const example = entity === "products" ? "Temporada, Laboratorio, Material" : "Cumpleaños, Talla, Empresa";

  return (
    <div className="space-y-5">
      {fields.length > 0 && (
        <ul className="divide-y divide-rule-soft rounded-xl border border-rule">
          {fields.map((field) => (
            <li key={field.id} className={`flex items-center gap-3 p-3 ${field.archived ? "opacity-60" : ""}`}>
              <span className="min-w-0 flex-1">
                <span className="block font-semibold">{field.label}</span>
                <span className="block text-sm text-ink-soft">
                  {typeName(field.type)}
                  {field.type === "CHOICE" && `: ${field.options.join(", ")}`}
                  {field.required && " · obligatorio"}
                  {field.archived && " · archivado"}
                </span>
              </span>
              <button
                type="button"
                disabled={busy}
                aria-label={field.archived ? `Restaurar ${field.label}` : `Archivar ${field.label}`}
                onClick={() => void act(() => api.archiveCustomField(businessId, entity, field.id, !field.archived))}
                className="grid size-9 place-items-center rounded-lg text-ink-soft hover:text-ink"
              >
                {field.archived ? <ArchiveRestore className="size-4" aria-hidden /> : <Archive className="size-4" aria-hidden />}
              </button>
            </li>
          ))}
        </ul>
      )}

      <form onSubmit={(event) => void add(event)} className="space-y-3 rounded-xl border border-rule p-3">
        <p className="text-sm font-semibold">Agregar un dato</p>
        <TextField label="Nombre" value={label} onChange={(event) => setLabel(event.target.value)} maxLength={40} placeholder={`Por ejemplo: ${example}`} autoComplete="off" />
        <Chips legend="Tipo" value={type} onChange={setType} options={TYPES} />
        {type === "CHOICE" && (
          <label className="block">
            <span className="text-sm font-semibold">Opciones, separadas por coma</span>
            <textarea
              value={options}
              onChange={(event) => setOptions(event.target.value)}
              rows={2}
              placeholder="Verano, Invierno, Todo el año"
              className="mt-1.5 w-full rounded-lg border border-rule bg-shelf-raised px-3 py-2 text-base"
            />
          </label>
        )}
        <label className="flex min-h-11 items-center gap-3 font-semibold">
          <input type="checkbox" className="size-5 accent-[var(--sign)]" checked={required} onChange={(event) => setRequired(event.target.checked)} />
          Obligatorio
        </label>
        <FormProblem message={problem} />
        <button type="submit" disabled={busy || !label.trim()} className="inline-flex h-11 items-center rounded-xl bg-ink px-4 font-semibold text-counter disabled:opacity-50">
          {busy ? "Guardando…" : "Agregar"}
        </button>
      </form>
    </div>
  );
}
