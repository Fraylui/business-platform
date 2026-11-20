"use client";

import { Plus } from "lucide-react";
import { useEffect, useState } from "react";
import { Chips, FormProblem, TextField } from "@/components/inventory/controls";
import { parsePercent, ruleText } from "@/domain/commissions";
import { parseMoney } from "@/domain/money";
import { api, errorMessage, type CommissionRule } from "@/lib/api";

type Kind = "PERCENT" | "FIXED" | "NONE";

interface CommissionRulesProps {
  businessId: string;
  productId: string;
  canManage: boolean;
}

interface Person {
  personId: string;
  name: string;
}

/** What each person earns for this product, set right where its price is. */
export function CommissionRules({ businessId, productId, canManage }: CommissionRulesProps) {
  const [rules, setRules] = useState<CommissionRule[] | null>(null);
  const [base, setBase] = useState<"CHARGED" | "LIST">("CHARGED");
  const [people, setPeople] = useState<Person[]>([]);
  const [editing, setEditing] = useState<{ personId: string | null; rule?: CommissionRule } | null>(null);
  const [revision, setRevision] = useState(0);
  const [failure, setFailure] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    api.commissionRules(businessId, productId).then(
      (loaded) => {
        if (active) setRules(loaded);
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, productId, revision]);

  useEffect(() => {
    if (!canManage) return;
    let active = true;
    api.commissionSettings(businessId).then((settings) => active && setBase(settings.base), () => undefined);
    api.staff(businessId).then(
      (staff) =>
        active &&
        setPeople(
          staff
            .filter((member) => member.status === "active")
            .map((member) => ({ personId: member.personId, name: [member.firstNames, member.paternalSurname].filter(Boolean).join(" ") })),
        ),
      () => undefined,
    );
    return () => {
      active = false;
    };
  }, [businessId, canManage]);

  if (failure) return null;
  const general = rules?.find((rule) => !rule.personId);
  const personal = rules?.filter((rule) => rule.personId) ?? [];
  const free = people.filter((person) => !personal.some((rule) => rule.personId === person.personId));

  return (
    <section aria-label="Comisión">
      <h3 className="text-sm font-semibold text-ink-soft">Comisión</h3>
      {!rules ? (
        <p className="py-2 text-sm text-ink-soft">Cargando…</p>
      ) : (
        <ul className="mt-1 divide-y divide-rule-soft border-y border-rule-soft">
          <li className="flex items-center justify-between gap-3 py-2">
            <span className="min-w-0">
              <span className="block">Para todos</span>
              <span className="block font-semibold">{general ? ruleText(general, base) : "Sin comisión"}</span>
            </span>
            {canManage && editing?.personId !== null && (
              <button type="button" onClick={() => setEditing({ personId: null, rule: general })} className="h-11 shrink-0 px-2 font-semibold underline underline-offset-4">
                Cambiar
              </button>
            )}
          </li>
          {personal.map((rule) => (
            <li key={rule.personId} className="flex items-center justify-between gap-3 py-2">
              <span className="min-w-0">
                <span className="block break-words">{rule.personName}</span>
                <span className="block font-semibold">{ruleText(rule, base)}</span>
              </span>
              {canManage && (
                <button type="button" onClick={() => setEditing({ personId: rule.personId, rule })} className="h-11 shrink-0 px-2 font-semibold underline underline-offset-4">
                  Cambiar
                </button>
              )}
            </li>
          ))}
        </ul>
      )}
      {canManage && !editing && free.length > 0 && (
        <button type="button" onClick={() => setEditing({ personId: "" })} className="mt-1 inline-flex h-11 items-center gap-1.5 font-semibold text-ink-mid hover:text-ink">
          <Plus className="size-4" aria-hidden />
          Comisión distinta para una persona
        </button>
      )}
      {editing && (
        <RuleEditor
          businessId={businessId}
          productId={productId}
          personId={editing.personId}
          rule={editing.rule}
          people={free}
          onCancel={() => setEditing(null)}
          onSaved={() => {
            setEditing(null);
            setRevision((value) => value + 1);
          }}
        />
      )}
    </section>
  );
}

interface EditorProps {
  businessId: string;
  productId: string;
  /** Null for everyone, empty while a person is still being chosen. */
  personId: string | null;
  rule?: CommissionRule;
  people: Person[];
  onCancel: () => void;
  onSaved: () => void;
}

function RuleEditor({ businessId, productId, personId, rule, people, onCancel, onSaved }: EditorProps) {
  const [kind, setKind] = useState<Kind>(rule?.kind ?? "PERCENT");
  const [value, setValue] = useState(rule?.kind === "PERCENT" ? String(rule.percent).replace(".", ",") : rule?.kind === "FIXED" ? ((rule.amountCents ?? 0) / 100).toFixed(2) : "");
  const [person, setPerson] = useState(personId ?? "");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const choosing = personId === "";

  const save = async () => {
    const chosen = personId === null ? undefined : person || undefined;
    if (choosing && !chosen) return setProblem("Elige a la persona.");
    const percent = kind === "PERCENT" ? parsePercent(value) : null;
    const amount = kind === "FIXED" ? parseMoney(value) : null;
    if (kind === "PERCENT" && percent === null) return setProblem("Escribe un porcentaje mayor que 0 y hasta 100.");
    if (kind === "FIXED" && (amount === null || amount <= 0)) return setProblem("Escribe el monto por unidad.");
    setBusy(true);
    setProblem(null);
    try {
      await api.changeCommissionRule(businessId, productId, {
        personId: chosen,
        kind,
        percent: percent ?? undefined,
        amountCents: amount ?? undefined,
      });
      onSaved();
    } catch (failure) {
      setProblem(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div role="group" aria-label="Cambiar comisión" className="mt-2 space-y-3 rounded-xl border border-rule bg-shelf-raised shadow-lift p-3">
      {choosing && (
        <label className="block text-sm font-semibold">
          Persona
          <select value={person} onChange={(event) => setPerson(event.target.value)} className="mt-1 block h-12 w-full rounded-lg border border-rule-strong bg-shelf-raised px-3 font-normal">
            <option value="">Elige…</option>
            {people.map((item) => (
              <option key={item.personId} value={item.personId}>
                {item.name}
              </option>
            ))}
          </select>
        </label>
      )}
      <Chips<Kind>
        legend={personId === null ? "Para todos" : "Para esta persona"}
        options={[
          { value: "PERCENT", label: "Porcentaje" },
          { value: "FIXED", label: "Monto fijo" },
          { value: "NONE", label: personId === null ? "Sin comisión" : "Como los demás" },
        ]}
        value={kind}
        onChange={(next) => {
          setKind(next);
          setValue("");
        }}
      />
      {kind !== "NONE" && (
        <TextField
          label={kind === "PERCENT" ? "Porcentaje (%)" : "Monto por unidad (S/)"}
          inputMode="decimal"
          value={value}
          onChange={(event) => setValue(event.target.value)}
          placeholder={kind === "PERCENT" ? "40" : "5.00"}
        />
      )}
      <FormProblem message={problem} />
      <div className="flex gap-2">
        <button type="button" disabled={busy} onClick={() => void save()} className="h-12 flex-1 rounded-xl bg-ink font-semibold text-counter disabled:opacity-60">
          {busy ? "Guardando" : "Guardar comisión"}
        </button>
        <button type="button" onClick={onCancel} className="h-12 px-3 font-semibold underline underline-offset-4">
          Cancelar
        </button>
      </div>
    </div>
  );
}
