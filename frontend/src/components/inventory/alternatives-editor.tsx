"use client";

import { LoaderCircle, Search, X } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { MAX_ALTERNATIVES, withAlternative } from "@/domain/inventory";
import { api, errorMessage, type ProductAlternative, type ProductSummary } from "@/lib/api";

interface AlternativesEditorProps {
  businessId: string;
  productId: string;
  canManage: boolean;
}

const label = (item: { name: string; brand?: string | null }) => (item.brand ? `${item.name} · ${item.brand}` : item.name);

/** What the counter offers when this product cannot be sold: out of stock, expired or blocked. */
export function AlternativesEditor({ businessId, productId, canManage }: AlternativesEditorProps) {
  const [chosen, setChosen] = useState<ProductAlternative[] | null>(null);
  const [typed, setTyped] = useState("");
  const [found, setFound] = useState<ProductSummary[]>([]);
  const [saving, setSaving] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const request = useRef(0);

  useEffect(() => {
    let active = true;
    api.productAlternatives(businessId, productId).then(
      (list) => {
        if (active) setChosen(list);
      },
      (reason: unknown) => {
        if (active) setProblem(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, productId]);

  useEffect(() => {
    const text = typed.trim();
    const current = ++request.current;
    if (text.length < 2) return;
    const timer = window.setTimeout(() => {
      api.products(businessId, { search: text }).then(
        (page) => {
          if (current === request.current) setFound(page.items.filter((item) => item.id !== productId).slice(0, 6));
        },
        () => undefined,
      );
    }, 220);
    return () => window.clearTimeout(timer);
  }, [businessId, productId, typed]);

  const save = async (next: ProductAlternative[]) => {
    if (!chosen || saving) return;
    const previous = chosen;
    setChosen(next);
    setSaving(true);
    setProblem(null);
    try {
      await api.changeProductAlternatives(businessId, productId, next.map((item) => item.id));
    } catch (reason) {
      setChosen(previous);
      setProblem(errorMessage(reason));
    } finally {
      setSaving(false);
    }
  };

  if (!chosen) {
    return problem ? <p className="text-sm text-danger">{problem}</p> : null;
  }
  if (!canManage && chosen.length === 0) return null;

  const full = chosen.length >= MAX_ALTERNATIVES;
  const searching = typed.trim().length >= 2;

  return (
    <section aria-labelledby={`alternatives-${productId}`} className="space-y-2">
      <div className="flex items-baseline justify-between gap-3">
        <h3 id={`alternatives-${productId}`} className="font-semibold">
          En su lugar
        </h3>
        {saving && <LoaderCircle className="size-4 animate-spin text-ink-soft" aria-label="Guardando" />}
      </div>
      <p className="text-sm text-ink-soft">Si este producto se agota, vence o está bloqueado, el mostrador ofrecerá estos.</p>

      {chosen.length > 0 && (
        <ul className="flex flex-wrap gap-2">
          {chosen.map((item) => (
            <li key={item.id} className="flex h-11 items-center gap-1 rounded-lg border border-rule-strong bg-shelf-raised pl-3">
              <span className="text-sm font-semibold">{label(item)}</span>
              {canManage ? (
                <button
                  type="button"
                  disabled={saving}
                  onClick={() => void save(chosen.filter((other) => other.id !== item.id))}
                  aria-label={`Quitar ${item.name}`}
                  className="grid size-11 place-items-center rounded-r-lg text-ink-soft hover:text-ink disabled:opacity-40"
                >
                  <X className="size-4" aria-hidden />
                </button>
              ) : (
                <span className="w-3" />
              )}
            </li>
          ))}
        </ul>
      )}

      {canManage && !full && (
        <div className="relative">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-soft" aria-hidden />
          <input
            type="search"
            value={typed}
            onChange={(event) => {
              setTyped(event.target.value);
              if (event.target.value.trim().length < 2) setFound([]);
            }}
            aria-label="Buscar un producto para ofrecer en su lugar"
            placeholder="Agregar alternativo"
            autoComplete="off"
            className="h-11 w-full rounded-lg border border-rule bg-well pr-3 pl-9 outline-none focus:border-notebook"
          />
        </div>
      )}
      {canManage && full && <p className="text-sm text-ink-soft">Ya elegiste {MAX_ALTERNATIVES}, el máximo.</p>}

      {searching && found.length > 0 && !full && (
        <ul className="divide-y divide-rule-soft rounded-lg border border-rule">
          {found.map((item) => {
            const already = chosen.some((other) => other.id === item.id);
            return (
              <li key={item.id}>
                <button
                  type="button"
                  disabled={already || saving}
                  onClick={() => {
                    setTyped("");
                    setFound([]);
                    void save(withAlternative(chosen, { id: item.id, name: item.name, brand: item.brand }, productId));
                  }}
                  className="flex min-h-11 w-full items-center justify-between gap-3 px-3 text-left disabled:opacity-45"
                >
                  <span className="text-sm font-semibold">{label(item)}</span>
                  <span className="shrink-0 text-xs text-ink-soft">{already ? "Ya elegido" : "Agregar"}</span>
                </button>
              </li>
            );
          })}
        </ul>
      )}
      {searching && found.length === 0 && <p className="text-sm text-ink-soft">Sin resultados.</p>}

      {problem && (
        <p role="alert" className="text-sm font-semibold text-danger">
          {problem}
        </p>
      )}
    </section>
  );
}
