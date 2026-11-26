"use client";

import { Plus, X } from "lucide-react";
import { useEffect, useState } from "react";
import { formatMoney, parseMoney } from "@/domain/money";
import { MAX_TIERS, validateTiers, type PriceTier } from "@/domain/wholesale";
import { api, errorMessage, type PresentationTiers } from "@/lib/api";
import { FormProblem, controlClass } from "./controls";

interface Row {
  quantity: string;
  price: string;
}

/**
 * "Precio por cantidad" for each presentation: from so many units on one line, each costs less. It appears only with
 * the WHOLESALE extra; without it the server says no and nothing is drawn.
 */
export function PriceTiers({ businessId, productId, canManage }: { businessId: string; productId: string; canManage: boolean }) {
  const [presentations, setPresentations] = useState<PresentationTiers[] | null>(null);
  const [version, setVersion] = useState(0);

  useEffect(() => {
    let active = true;
    api.productTiers(businessId, productId).then(
      (loaded) => active && setPresentations(loaded),
      () => active && setPresentations(null),
    );
    return () => {
      active = false;
    };
  }, [businessId, productId, version]);

  if (!presentations) return null;
  if (!canManage && presentations.every((presentation) => presentation.tiers.length === 0)) return null;

  return (
    <section aria-labelledby={`tiers-${productId}`} className="space-y-2">
      <h3 id={`tiers-${productId}`} className="font-semibold">
        Precio por cantidad
      </h3>
      <p className="text-sm text-ink-soft">Desde cierta cantidad en una venta, cada unidad cuesta menos. Hasta {MAX_TIERS} precios por presentación.</p>
      <ul className="divide-y divide-rule-soft border-y border-rule-soft">
        {presentations.map((presentation) => (
          <TierRow
            key={presentation.presentationId}
            businessId={businessId}
            productId={productId}
            presentation={presentation}
            canManage={canManage}
            showName={presentations.length > 1}
            onSaved={() => setVersion((value) => value + 1)}
          />
        ))}
      </ul>
    </section>
  );
}

function TierRow({
  businessId,
  productId,
  presentation,
  canManage,
  showName,
  onSaved,
}: {
  businessId: string;
  productId: string;
  presentation: PresentationTiers;
  canManage: boolean;
  showName: boolean;
  onSaved: () => void;
}) {
  const [rows, setRows] = useState<Row[] | null>(null);
  const [saving, setSaving] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);

  const parsed: PriceTier[] | null = rows
    ? rows.every((row) => /^\d+$/.test(row.quantity.trim()) && parseMoney(row.price) !== null)
      ? rows.map((row) => ({ minQuantity: Number(row.quantity), priceCents: parseMoney(row.price) ?? 0 }))
      : null
    : null;
  const problem = rows ? (parsed ? validateTiers(presentation.priceCents, parsed) : "Escribe la cantidad en unidades enteras y el precio.") : null;

  const save = async () => {
    if (!parsed || problem) return;
    setSaving(true);
    setFailure(null);
    try {
      await api.saveTiers(businessId, productId, presentation.presentationId, parsed);
      setRows(null);
      onSaved();
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setSaving(false);
    }
  };

  return (
    <li className="py-2.5">
      <div className="flex items-baseline justify-between gap-3">
        <span className="min-w-0">
          {showName && <span className="block font-medium">{presentation.name}</span>}
          <span className="block font-mono text-xs text-ink-soft tabular">Normal {formatMoney(presentation.priceCents)}</span>
        </span>
        {canManage && !rows && (
          <button
            type="button"
            onClick={() => setRows(presentation.tiers.map((tier) => ({ quantity: String(tier.minQuantity), price: (tier.priceCents / 100).toFixed(2) })))}
            className="h-11 shrink-0 rounded-lg px-3 text-sm font-semibold hover:bg-shelf"
          >
            {presentation.tiers.length > 0 ? "Cambiar" : "Agregar"}
          </button>
        )}
      </div>

      {!rows ? (
        presentation.tiers.length > 0 ? (
          <ul className="mt-1 space-y-0.5">
            {presentation.tiers.map((tier) => (
              <li key={tier.minQuantity} className="flex items-baseline justify-between gap-3 text-[15px]">
                <span>Desde {tier.minQuantity} u.</span>
                <span className="font-mono font-semibold tabular">{formatMoney(tier.priceCents)}</span>
              </li>
            ))}
          </ul>
        ) : (
          <p className="mt-0.5 text-sm text-ink-soft">Siempre a precio normal.</p>
        )
      ) : (
        <div className="mt-2 space-y-2">
          {rows.map((row, index) => (
            <div key={index} className="flex items-center gap-2">
              <span className="text-sm text-ink-mid">Desde</span>
              <input
                inputMode="numeric"
                value={row.quantity}
                aria-label={`Cantidad mínima del precio ${index + 1}`}
                onChange={(event) => setRows(rows.map((item, position) => (position === index ? { ...item, quantity: event.target.value.replace(/\D/g, "") } : item)))}
                className={`${controlClass} h-11 max-w-20 text-right tabular`}
              />
              <span className="text-sm text-ink-mid">u. a</span>
              <input
                inputMode="decimal"
                value={row.price}
                aria-label={`Precio ${index + 1}`}
                onChange={(event) => setRows(rows.map((item, position) => (position === index ? { ...item, price: event.target.value.replace(/[^\d.,]/g, "") } : item)))}
                className={`${controlClass} h-11 max-w-24 text-right tabular`}
              />
              <button
                type="button"
                onClick={() => setRows(rows.filter((_, position) => position !== index))}
                aria-label={`Quitar el precio ${index + 1}`}
                className="grid size-11 place-items-center rounded-lg text-ink-soft hover:bg-shelf hover:text-ink"
              >
                <X className="size-4" aria-hidden />
              </button>
            </div>
          ))}
          {rows.length < MAX_TIERS && (
            <button
              type="button"
              onClick={() => setRows([...rows, { quantity: "", price: "" }])}
              className="flex h-11 items-center gap-2 rounded-lg px-2 text-sm font-semibold hover:bg-shelf"
            >
              <Plus className="size-4" aria-hidden />
              Otro precio por cantidad
            </button>
          )}
          {rows.length > 0 && problem && <p className="text-sm font-semibold text-danger">{problem}</p>}
          <FormProblem message={failure} />
          <div className="flex gap-2">
            <button
              type="button"
              disabled={saving || (rows.length > 0 && problem !== null)}
              onClick={() => void save()}
              className="h-11 rounded-xl bg-ink px-4 text-sm font-semibold text-counter disabled:opacity-50"
            >
              {saving ? "Guardando…" : "Guardar"}
            </button>
            <button type="button" onClick={() => setRows(null)} className="h-11 rounded-xl px-3 text-sm font-semibold hover:bg-shelf">
              Cancelar
            </button>
          </div>
        </div>
      )}
    </li>
  );
}
