"use client";

import { LoaderCircle } from "lucide-react";
import { useEffect, useState } from "react";
import { Switch } from "@/components/ui/settings";
import { api, errorMessage, type ProductTax } from "@/lib/api";

const TREATMENTS: { value: ProductTax["treatment"]; label: string; detail: string }[] = [
  { value: "TAXED", label: "Con IGV", detail: "La mayoría de productos" },
  { value: "EXEMPT", label: "Exonerado", detail: "Por ejemplo, libros" },
  { value: "UNAFFECTED", label: "Inafecto", detail: "Fuera del IGV por ley" },
];

/**
 * How this product goes on an electronic receipt. It appears only for businesses that invoice: for the rest it would
 * be noise about SUNAT they never use.
 */
export function ProductTaxEditor({ businessId, productId, canManage }: { businessId: string; productId: string; canManage: boolean }) {
  const [tax, setTax] = useState<ProductTax | null>(null);
  const [saving, setSaving] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    api.productTax(businessId, productId).then(
      (loaded) => active && setTax(loaded),
      () => active && setTax(null),
    );
    return () => {
      active = false;
    };
  }, [businessId, productId]);

  if (!tax?.invoicing) return null;

  const save = async (next: ProductTax) => {
    const previous = tax;
    setTax(next);
    setSaving(true);
    setProblem(null);
    try {
      setTax(await api.changeProductTax(businessId, productId, { treatment: next.treatment, rateBasisPoints: next.treatment === "TAXED" ? next.rateBasisPoints : undefined, plasticBag: next.plasticBag }));
    } catch (reason) {
      setTax(previous);
      setProblem(errorMessage(reason));
    } finally {
      setSaving(false);
    }
  };

  return (
    <section aria-labelledby={`tax-${productId}`} className="space-y-2">
      <div className="flex items-baseline justify-between gap-3">
        <h3 id={`tax-${productId}`} className="font-semibold">
          En la boleta o factura
        </h3>
        {saving && <LoaderCircle className="size-4 animate-spin text-ink-soft" aria-label="Guardando" />}
      </div>
      <div role="radiogroup" aria-label="Impuesto" className="grid grid-cols-3 gap-2">
        {TREATMENTS.map((option) => {
          const selected = tax.treatment === option.value;
          return (
            <button
              key={option.value}
              type="button"
              role="radio"
              aria-checked={selected}
              disabled={!canManage || saving}
              onClick={() => void save({ ...tax, treatment: option.value, plasticBag: option.value === "TAXED" && tax.plasticBag })}
              className={`rounded-lg border p-2.5 text-left disabled:cursor-not-allowed ${selected ? "border-ink bg-shelf-raised" : "border-rule hover:border-rule-strong"}`}
            >
              <span className="block text-sm font-semibold">{option.label}</span>
              <span className="block text-xs text-ink-soft">{option.detail}</span>
            </button>
          );
        })}
      </div>
      {tax.treatment === "TAXED" && (
        <Switch
          label="Es bolsa plástica"
          detail="Cada bolsa lleva S/ 0.50 de impuesto (ICBPER). Ponle un precio mayor a eso."
          checked={tax.plasticBag}
          disabled={!canManage || saving}
          onChange={(plasticBag) => void save({ ...tax, plasticBag })}
        />
      )}
      {problem && <p className="text-sm text-danger">{problem}</p>}
    </section>
  );
}
