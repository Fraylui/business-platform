"use client";

import { X } from "lucide-react";
import { useEffect, useState } from "react";
import { formatMoney } from "@/domain/money";
import { api, errorMessage, type Recipe } from "@/lib/api";
import { ProductPicker } from "./product-picker";

interface Row {
  ingredientId: string;
  name: string;
  amount: string;
}

/** Reads "0.25" or "0,25" as thousandths; anything else is not a quantity. */
export function recipeQuantity(text: string): number | null {
  const value = Number(text.trim().replace(",", "."));
  if (!Number.isFinite(value) || value <= 0) return null;
  return Math.round(value * 1000);
}

/** What one plate of the dish takes from stock, and what it costs. Shown only with recipes on. */
export function RecipeEditor({ businessId, productId, canManage }: { businessId: string; productId: string; canManage: boolean }) {
  const [recipe, setRecipe] = useState<Recipe | null>(null);
  const [rows, setRows] = useState<Row[] | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let active = true;
    api.capabilities(businessId).then((value) => {
      if (!active || !value.enabled.includes("RECIPES")) return;
      api.recipe(businessId, productId).then(
        (found) => {
          if (!active) return;
          setRecipe(found);
          setRows(found.lines.map((line) => ({ ingredientId: line.ingredientId, name: line.name, amount: String(line.quantity / 1000) })));
        },
        (reason: unknown) => active && setProblem(errorMessage(reason)),
      );
    }, () => undefined);
    return () => {
      active = false;
    };
  }, [businessId, productId]);

  if (!rows) return problem ? <p className="text-sm text-danger">{problem}</p> : null;
  if (!canManage && rows.length === 0) return null;

  const save = async () => {
    const lines = rows.map((row) => ({ ingredientId: row.ingredientId, quantity: recipeQuantity(row.amount) }));
    if (lines.some((line) => line.quantity === null)) {
      setProblem("Escribe cuánto lleva cada insumo, por ejemplo 0.25.");
      return;
    }
    setSaving(true);
    setProblem(null);
    try {
      const saved = await api.saveRecipe(businessId, productId, lines.map((line) => ({ ingredientId: line.ingredientId, quantity: line.quantity as number })));
      setRecipe(saved);
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setSaving(false);
    }
  };

  return (
    <section aria-labelledby={`recipe-${productId}`} className="space-y-2">
      <h3 id={`recipe-${productId}`} className="font-semibold">Receta</h3>
      <p className="text-sm text-ink-soft">Lo que lleva un plato. Al venderlo se descuentan estos insumos y ves cuánto te cuesta.</p>
      <ul className="space-y-2">
        {rows.map((row, index) => (
          <li key={row.ingredientId} className="flex items-center gap-2">
            <span className="min-w-0 flex-1 truncate">{row.name}</span>
            <input
              aria-label={`Cantidad de ${row.name}`}
              inputMode="decimal"
              disabled={!canManage}
              className="h-11 w-24 rounded-lg border border-rule-strong px-3 text-right tabular-nums"
              value={row.amount}
              onChange={(event) => setRows(rows.map((item, position) => (position === index ? { ...item, amount: event.target.value } : item)))}
            />
            {canManage && (
              <button type="button" aria-label={`Quitar ${row.name}`} className="grid size-11 place-items-center rounded-lg border border-rule-strong"
                onClick={() => setRows(rows.filter((_, position) => position !== index))}>
                <X className="size-4" aria-hidden />
              </button>
            )}
          </li>
        ))}
      </ul>
      {recipe?.costCents != null && <p className="font-semibold">Costo por plato: {formatMoney(recipe.costCents)}</p>}
      {canManage && (
        <>
          <ProductPicker
            businessId={businessId}
            exclude={[productId, ...rows.map((row) => row.ingredientId)]}
            label="Agregar insumo"
            onPick={(item) => setRows([...rows, { ingredientId: item.id, name: item.name, amount: "1" }])}
          />
          <button type="button" disabled={saving} onClick={() => void save()} className="h-11 rounded-lg bg-sign px-4 font-semibold text-on-sign disabled:opacity-60">
            Guardar receta
          </button>
        </>
      )}
      {problem && <p className="text-sm text-danger">{problem}</p>}
    </section>
  );
}
