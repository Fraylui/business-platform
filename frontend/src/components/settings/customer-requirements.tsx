"use client";

import { Lock } from "lucide-react";
import { useEffect, useState } from "react";
import { FormProblem } from "@/components/inventory/controls";
import { SaveStatus } from "@/components/ui/settings";
import { Loading } from "@/components/ui/page";
import { api, errorMessage, type CustomerRequirements } from "@/lib/api";

type Field = keyof CustomerRequirements;
type When = CustomerRequirements[Field];

const FIELDS: { key: Field; label: string }[] = [
  { key: "phone", label: "Celular" },
  { key: "document", label: "DNI o RUC" },
  { key: "address", label: "Dirección" },
];

const WHEN_LABELS: Record<When, string> = { NEVER: "Nunca", ON_CREDIT: "Al fiar", ON_INVOICE: "Al facturar", ALWAYS: "Siempre" };

/**
 * Which customer data this business asks for, and when. Every business sets it the way it works; "when invoicing"
 * and the law's own lock appear only for businesses that invoice.
 */
export function CustomerRequirementsSettings({ businessId }: { businessId: string }) {
  const [rules, setRules] = useState<CustomerRequirements | null>(null);
  const [invoicing, setInvoicing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([api.customerRequirements(businessId), api.invoicingSetup(businessId).catch(() => null)]).then(
      ([loaded, setup]) => {
        if (!active) return;
        setRules(loaded);
        setInvoicing(Boolean(setup?.extraEnabled));
      },
      (reason: unknown) => active && setProblem(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  if (!rules) return problem ? <FormProblem message={problem} /> : <Loading shape="block" />;

  const choose = async (field: Field, when: When) => {
    const previous = rules;
    const next = { ...rules, [field]: when };
    setRules(next);
    setSaving(true);
    setSaved(false);
    setProblem(null);
    try {
      setRules(await api.changeCustomerRequirements(businessId, next));
      setSaved(true);
    } catch (reason) {
      setRules(previous);
      setProblem(errorMessage(reason));
    } finally {
      setSaving(false);
    }
  };

  const options: When[] = invoicing ? ["NEVER", "ON_CREDIT", "ON_INVOICE", "ALWAYS"] : ["NEVER", "ON_CREDIT", "ALWAYS"];

  return (
    <div>
      <div className="divide-y divide-rule-soft rounded-xl border border-rule">
        <p className="flex items-center justify-between gap-3 px-3 py-3 text-sm">
          <span className="font-semibold">Nombre o razón social</span>
          <span className="text-ink-soft">Siempre</span>
        </p>
        {FIELDS.map((field) => (
          <div key={field.key} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5">
            <span className="text-sm font-semibold">{field.label}</span>
            <div role="radiogroup" aria-label={`Cuándo pedir ${field.label.toLowerCase()}`} className="flex flex-wrap gap-1 rounded-lg bg-well p-1">
              {options.map((when) => {
                const selected = rules[field.key] === when || (!options.includes(rules[field.key]) && when === "NEVER");
                return (
                  <button
                    key={when}
                    type="button"
                    role="radio"
                    aria-checked={selected}
                    disabled={saving}
                    onClick={() => void choose(field.key, when)}
                    className={`h-8 rounded-md px-2.5 text-[13px] font-semibold transition-colors ${selected ? "bg-shelf-raised text-ink shadow-lift" : "text-ink-mid hover:text-ink"}`}
                  >
                    {WHEN_LABELS[when]}
                  </button>
                );
              })}
            </div>
          </div>
        ))}
      </div>
      {invoicing && (
        <p className="mt-3 flex items-start gap-2 text-sm text-ink-soft">
          <Lock className="mt-0.5 size-4 shrink-0" aria-hidden />
          Por ley, la factura siempre pide el RUC y la razón social, y la boleta de más de S/ 700 pide el documento del cliente.
        </p>
      )}
      <SaveStatus saving={saving} saved={saved} />
      <FormProblem message={problem} />
    </div>
  );
}
