"use client";

import { AlertTriangle, FileText, Search, ShieldCheck, Wrench, X } from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";
import {
  availableStock,
  BASE_UNIT,
  formatMoney,
  formatQuantity,
  searchItems,
  type CatalogItem,
  type Inventory,
  type SaleLine,
} from "@/domain/sale";

interface ShelfProps {
  catalog: CatalogItem[];
  inventory: Inventory;
  lines: SaleLine[];
  onPick: (item: CatalogItem) => void;
}

const LOW_STOCK = 5 * BASE_UNIT;

function startingPrice(item: CatalogItem): number {
  return item.options ? Math.min(...item.options.map((option) => option.priceCents)) : item.priceCents;
}

function Price({ item, className }: { item: CatalogItem; className: string }) {
  const hasRange = item.options && item.options.length > 1;
  return (
    <span className="block whitespace-nowrap">
      {hasRange && <span className="block text-xs font-semibold text-ink-soft">desde</span>}
      <span className={`block font-display leading-none font-black tabular ${className}`}>
        {formatMoney(startingPrice(item))}
      </span>
    </span>
  );
}

function quantityInSale(item: CatalogItem, lines: SaleLine[]): number {
  return lines.filter((line) => line.itemId === item.id).reduce((total, line) => total + line.quantity, 0);
}

export function Shelf({ catalog, inventory, lines, onPick }: ShelfProps) {
  const [query, setQuery] = useState("");
  const [activeLine, setActiveLine] = useState<string | null>(null);
  const [tapped, setTapped] = useState<string | null>(null);
  const searchRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      const typing = (event.target as HTMLElement).tagName === "INPUT";
      if (event.key === "/" && !typing) {
        event.preventDefault();
        searchRef.current?.focus();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const productLines = useMemo(() => [...new Set(catalog.map((item) => item.line))], [catalog]);

  const results = useMemo(() => {
    const found = searchItems(catalog, query);
    return activeLine ? found.filter((item) => item.line === activeLine) : found;
  }, [catalog, query, activeLine]);

  const stockOf = (item: CatalogItem) => availableStock(item, {}, lines, inventory, catalog);
  const browsing = !query.trim() && !activeLine;
  const frequent = catalog.filter((item) => item.frequent);

  const pick = (item: CatalogItem) => {
    setTapped(item.id);
    onPick(item);
    setQuery("");
    window.setTimeout(() => setTapped(null), 180);
  };

  const pickFirst = () => {
    const first = results.find((item) => stockOf(item) > 0);
    if (!first) return;
    pick(first);
  };

  return (
    <section aria-label="Productos y servicios" className="min-w-0">
      <div className="sticky top-0 z-10 -mx-4 bg-counter/95 px-4 pt-3 pb-2 backdrop-blur-sm sm:-mx-6 sm:px-6">
        <div className="relative">
          <Search className="pointer-events-none absolute top-1/2 left-4 size-5 -translate-y-1/2 text-ink-soft" aria-hidden />
          <input
            ref={searchRef}
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                event.preventDefault();
                pickFirst();
              }
              if (event.key === "Escape") setQuery("");
            }}
            type="search"
            inputMode="search"
            autoComplete="off"
            enterKeyHint="done"
            aria-label="Buscar producto o servicio"
            placeholder="Buscar producto"
            className="h-14 w-full rounded-xl border border-rule bg-well pr-12 pl-12 text-lg text-ink outline-none transition-colors placeholder:text-ink-soft focus:border-notebook focus:bg-shelf-raised [&::-webkit-search-cancel-button]:hidden"
          />
          {query && (
            <button
              type="button"
              onClick={() => {
                setQuery("");
                searchRef.current?.focus();
              }}
              aria-label="Borrar búsqueda"
              className="absolute top-1/2 right-1.5 grid size-11 -translate-y-1/2 place-items-center rounded-lg text-ink-soft hover:text-ink"
            >
              <X className="size-5" aria-hidden />
            </button>
          )}
        </div>

        <div className="no-scrollbar mt-2 -mr-4 flex gap-1 overflow-x-auto pr-4 sm:-mr-6 sm:pr-6" role="group" aria-label="Filtrar por línea">
          {[null, ...productLines].map((line) => {
            const selected = activeLine === line;
            return (
              <button
                key={line ?? "all"}
                type="button"
                aria-pressed={selected}
                onClick={() => setActiveLine(line)}
                className={`h-11 shrink-0 border-b-[3px] px-3 text-sm font-semibold whitespace-nowrap transition-colors ${
                  selected ? "border-sign text-ink" : "border-transparent text-ink-soft hover:text-ink"
                }`}
              >
                {line ?? "Todo"}
              </button>
            );
          })}
        </div>
      </div>

      {browsing && frequent.length > 0 && (
        <div className="mt-3">
          <h2 className="font-display text-xl font-extrabold tracking-wide text-ink-mid uppercase">Lo que más sale</h2>
          <ul className="mt-2 grid grid-cols-[repeat(auto-fill,minmax(min(100%,10rem),1fr))] gap-2 sm:grid-cols-[repeat(auto-fill,minmax(min(100%,12rem),1fr))]">
            {frequent.map((item) => {
              const stock = stockOf(item);
              const count = quantityInSale(item, lines);
              return (
                <li key={item.id} className="relative">
                  <button
                    type="button"
                    disabled={stock <= 0}
                    onClick={() => pick(item)}
                    className={`price-tag flex h-full min-h-24 w-full flex-col justify-between bg-shelf-raised py-2.5 pr-3 pl-8 text-left transition-colors hover:bg-well active:bg-well disabled:opacity-45 ${
                      tapped === item.id ? "tag-tapped" : ""
                    }`}
                  >
                    <span className="line-clamp-2 text-[0.9375rem] leading-tight font-semibold">{item.name}</span>
                    <span className="mt-2">
                      {stock <= 0 ? (
                        <span className="font-display text-2xl leading-none font-black">Agotado</span>
                      ) : (
                        <Price item={item} className="text-[1.75rem]" />
                      )}
                    </span>
                  </button>
                  {count > 0 && (
                    <span className="pointer-events-none absolute top-1.5 right-1.5 grid h-7 min-w-7 place-items-center rounded-full bg-ink px-1.5 font-mono text-sm font-semibold text-counter tabular">
                      {count}
                      <span className="sr-only"> en la venta</span>
                    </span>
                  )}
                </li>
              );
            })}
          </ul>
        </div>
      )}

      <div className="mt-5 pb-40 lg:pb-8">
        <h2 className="font-display text-xl font-extrabold tracking-wide text-ink-mid uppercase">
          {browsing ? "Todo el catálogo" : `${results.length} ${results.length === 1 ? "resultado" : "resultados"}`}
        </h2>

        {results.length === 0 ? (
          <div className="mt-3 border-y border-dashed border-rule-strong py-8 text-center">
            <p className="text-lg font-semibold">No encontramos “{query}”</p>
            <p className="mt-1 text-ink-soft">Revisa cómo está escrito o busca otra palabra.</p>
            <button
              type="button"
              onClick={() => {
                setQuery("");
                setActiveLine(null);
              }}
              className="mt-3 h-11 rounded-lg px-4 font-semibold text-notebook underline underline-offset-4"
            >
              Ver todo el catálogo
            </button>
          </div>
        ) : (
          <ul className="mt-1 divide-y divide-rule-soft">
            {results.map((item) => {
              const stock = stockOf(item);
              const empty = stock <= 0;
              const low = !empty && Number.isFinite(stock) && stock <= LOW_STOCK && item.kind === "product";
              const count = quantityInSale(item, lines);
              return (
                <li key={item.id}>
                  <button
                    type="button"
                    disabled={empty}
                    onClick={() => pick(item)}
                    className="grid min-h-16 w-full grid-cols-[1fr_auto] items-center gap-x-3 py-2.5 text-left transition-colors hover:bg-shelf active:bg-well disabled:opacity-50 sm:px-2"
                  >
                    <span className="min-w-0">
                      <span className="block font-semibold">
                        {item.name}
                        {count > 0 && <span className="ml-2 font-mono text-sm text-sign tabular">×{count}</span>}
                      </span>
                      <span className="mt-0.5 flex flex-wrap items-center gap-x-2.5 gap-y-0.5 text-sm text-ink-soft">
                        {item.kind === "service" && (
                          <span className="inline-flex items-center gap-1">
                            <Wrench className="size-3.5" aria-hidden />
                            Servicio
                          </span>
                        )}
                        {item.kind === "combo" && <span>Combo</span>}
                        {item.kind === "product" && !empty && !low && Number.isFinite(stock) && (
                          <span>Hay {formatQuantity(stock, item.unitLabel)}</span>
                        )}
                        {low && <span className="font-semibold text-warn">Quedan {formatQuantity(stock, item.unitLabel)}</span>}
                        {empty && <span className="font-semibold text-danger">Agotado</span>}
                        {item.expiryLabel && (
                          <span className={item.expiringSoon ? "inline-flex items-center gap-1 font-semibold text-warn" : ""}>
                            {item.expiringSoon && <AlertTriangle className="size-3.5" aria-hidden />}
                            {item.expiryLabel}
                          </span>
                        )}
                        {item.requiresPrescription && (
                          <span className="inline-flex items-center gap-1 font-semibold text-notebook">
                            <FileText className="size-3.5" aria-hidden />
                            Con receta
                          </span>
                        )}
                        {item.warrantyMonths && (
                          <span className="inline-flex items-center gap-1">
                            <ShieldCheck className="size-3.5" aria-hidden />
                            Garantía {item.warrantyMonths} {item.warrantyMonths === 1 ? "mes" : "meses"}
                          </span>
                        )}
                        {item.compatibility && <span>Para {item.compatibility}</span>}
                      </span>
                    </span>
                    <span className="text-right">
                      <Price item={item} className="text-2xl" />
                    </span>
                  </button>
                </li>
              );
            })}
          </ul>
        )}
      </div>
    </section>
  );
}
