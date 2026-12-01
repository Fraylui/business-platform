"use client";

import { X } from "lucide-react";
import { useEffect, useState } from "react";
import { api, errorMessage } from "@/lib/api";
import { ProductPicker } from "./product-picker";

interface Group {
  name: string;
  required: boolean;
  options: { productId: string; name: string }[];
}

/** The groups a menu offers, such as Entrada and Segundo, and the dishes to choose from in each. Only for services. */
export function ComboEditor({ businessId, productId, service, canManage }: { businessId: string; productId: string; service: boolean; canManage: boolean }) {
  const [groups, setGroups] = useState<Group[] | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    if (!service) return;
    let active = true;
    api.capabilities(businessId).then((value) => {
      if (!active || !value.enabled.includes("COMBOS")) return;
      api.combo(businessId, productId).then(
        (combo) => active && setGroups(combo.groups.map((group) => ({ name: group.name, required: group.required, options: group.options }))),
        (reason: unknown) => active && setProblem(errorMessage(reason)),
      );
    }, () => undefined);
    return () => {
      active = false;
    };
  }, [businessId, productId, service]);

  if (!groups) return problem ? <p className="text-sm text-danger">{problem}</p> : null;
  if (!canManage && groups.length === 0) return null;

  const change = (index: number, next: Group) => {
    setSaved(false);
    setGroups(groups.map((group, position) => (position === index ? next : group)));
  };

  const save = async () => {
    setSaving(true);
    setProblem(null);
    try {
      const combo = await api.saveCombo(
        businessId,
        productId,
        groups.map((group) => ({ name: group.name, required: group.required, optionIds: group.options.map((option) => option.productId) })),
      );
      setGroups(combo.groups.map((group) => ({ name: group.name, required: group.required, options: group.options })));
      setSaved(true);
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setSaving(false);
    }
  };

  return (
    <section aria-labelledby={`combo-${productId}`} className="space-y-3">
      <h3 id={`combo-${productId}`} className="font-semibold">Menú</h3>
      <p className="text-sm text-ink-soft">Lo que el cliente elige en este menú. Cada opción descuenta su propio stock o su receta.</p>
      {groups.map((group, index) => (
        <div key={index} className="space-y-2 rounded-xl border border-rule-soft p-3">
          <div className="flex items-center gap-2">
            <input
              aria-label="Nombre del grupo"
              disabled={!canManage}
              maxLength={40}
              className="h-11 min-w-0 flex-1 rounded-lg border border-rule-strong px-3 font-semibold"
              value={group.name}
              onChange={(event) => change(index, { ...group, name: event.target.value })}
            />
            <label className="flex min-h-11 items-center gap-2 text-sm">
              <input type="checkbox" className="size-5" disabled={!canManage} checked={!group.required}
                onChange={(event) => change(index, { ...group, required: !event.target.checked })} />
              Opcional
            </label>
            {canManage && (
              <button type="button" aria-label={`Quitar ${group.name}`} className="grid size-11 place-items-center rounded-lg border border-rule-strong"
                onClick={() => setGroups(groups.filter((_, position) => position !== index))}>
                <X className="size-4" aria-hidden />
              </button>
            )}
          </div>
          <ul className="flex flex-wrap gap-2">
            {group.options.map((option) => (
              <li key={option.productId} className="flex h-11 items-center gap-1 rounded-lg border border-rule-strong bg-shelf-raised pl-3">
                <span className="text-sm font-semibold">{option.name}</span>
                {canManage && (
                  <button type="button" aria-label={`Quitar ${option.name}`} className="grid size-11 place-items-center text-ink-soft hover:text-ink"
                    onClick={() => change(index, { ...group, options: group.options.filter((other) => other.productId !== option.productId) })}>
                    <X className="size-4" aria-hidden />
                  </button>
                )}
              </li>
            ))}
          </ul>
          {canManage && group.options.length < 12 && (
            <ProductPicker
              businessId={businessId}
              exclude={[productId, ...group.options.map((option) => option.productId)]}
              label={`Agregar opción a ${group.name || "este grupo"}`}
              onPick={(item) => change(index, { ...group, options: [...group.options, { productId: item.id, name: item.name }] })}
            />
          )}
        </div>
      ))}
      {canManage && (
        <div className="flex flex-wrap gap-2">
          <button type="button" disabled={groups.length >= 6} onClick={() => setGroups([...groups, { name: groups.length === 0 ? "Entrada" : "Segundo", required: true, options: [] }])}
            className="h-11 rounded-lg border border-rule-strong px-4 font-semibold disabled:opacity-45">
            Agregar grupo
          </button>
          <button type="button" disabled={saving} onClick={() => void save()} className="h-11 rounded-lg bg-sign px-4 font-semibold text-on-sign disabled:opacity-60">
            {saved ? "Menú guardado" : "Guardar menú"}
          </button>
        </div>
      )}
      {problem && <p className="text-sm text-danger">{problem}</p>}
    </section>
  );
}
