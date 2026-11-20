"use client";

import { FileText, LoaderCircle, PackagePlus, Search, ShieldCheck, Wrench, X } from "lucide-react";
import Link from "next/link";
import type { RefObject } from "react";
import { availabilityLabel, sellVerdict } from "@/domain/counter";
import { formatMoney } from "@/domain/money";
import type { SaleItem } from "@/lib/api";

interface CatalogShelfProps {
  searchRef: RefObject<HTMLInputElement | null>;
  query: string;
  line: string | null;
  brand: string | null;
  lines: string[];
  items: SaleItem[];
  otherItems: SaleItem[];
  frequent: boolean;
  loading: boolean;
  error: string | null;
  allowWithoutStock: boolean;
  countInSale: (productId: string) => number;
  onQuery: (query: string) => void;
  onSubmit: (query: string) => void;
  onLine: (line: string | null) => void;
  onBrand: (brand: string | null) => void;
  onPick: (item: SaleItem, presentationId?: string) => void;
  onRetry: () => void;
  /** Present only when the business sells misc items and the role allows it. */
  onMisc?: (name: string) => void;
}

function Chip({ selected, label, onClick }: { selected: boolean; label: string; onClick: () => void }) {
  return (
    <button
      type="button"
      aria-pressed={selected}
      onClick={onClick}
      className={`h-11 shrink-0 border-b-[3px] px-3 text-sm font-semibold whitespace-nowrap transition-colors ${
        selected ? "border-sign text-ink" : "border-transparent text-ink-soft hover:text-ink"
      }`}
    >
      {label}
    </button>
  );
}

/** A tag from the shelf: what sells most stays one tap away. */
function FrequentTag({ item, count, allowWithoutStock, onPick }: { item: SaleItem; count: number; allowWithoutStock: boolean; onPick: () => void }) {
  const verdict = sellVerdict(item, allowWithoutStock);
  return (
    <li className="tag-lift relative transition-transform duration-150 hover:-translate-y-0.5 has-[:active]:translate-y-0">
      <button
        type="button"
        disabled={!verdict.sellable}
        onClick={onPick}
        className="price-tag flex h-full min-h-26 w-full flex-col justify-between bg-shelf-raised py-3 pr-3 pl-8 text-left transition-colors active:bg-well disabled:opacity-45"
      >
        <span className="line-clamp-2 text-[0.9375rem] leading-tight font-medium">{item.name}</span>
        <span className="mt-2 block">
          <span className="block font-display text-[1.5rem] leading-none font-semibold whitespace-nowrap sm:text-[1.75rem]">
            {verdict.sellable ? formatMoney(item.presentations[0].priceCents) : availabilityLabel(item)}
          </span>
          {verdict.sellable && (
            <span className={`mt-1.5 block font-mono text-[11px] ${item.availability === "AVAILABLE" ? "text-ink-faint" : "text-ink-soft"}`}>{availabilityLabel(item)}</span>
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
}

function ProductRow({
  item,
  count,
  allowWithoutStock,
  onPick,
  onSearch,
}: {
  item: SaleItem;
  count: number;
  allowWithoutStock: boolean;
  onPick: (presentationId?: string) => void;
  onSearch: (name: string) => void;
}) {
  const verdict = sellVerdict(item, allowWithoutStock);
  const single = item.presentations.length === 1;
  const attention = item.availability !== "AVAILABLE" && item.availability !== "SERVICE";
  return (
    <li className="py-2.5">
      <div className="flex flex-wrap items-center gap-x-3 gap-y-2 sm:px-2">
        <button
          type="button"
          disabled={!verdict.sellable}
          onClick={() => onPick()}
          className="min-h-12 min-w-44 flex-1 text-left disabled:cursor-not-allowed disabled:opacity-60"
        >
          <span className="block font-semibold">
            {item.name}
            {item.brand && <span className="font-normal text-ink-soft"> · {item.brand}</span>}
            {count > 0 && <span className="ml-2 font-mono text-sm text-sign tabular">×{count}</span>}
          </span>
          <span className="mt-0.5 flex flex-wrap items-center gap-x-2.5 gap-y-0.5 text-sm text-ink-soft">
            <span className={`inline-flex items-center gap-1 ${attention ? "font-semibold text-danger" : ""}`}>
              {item.service && <Wrench className="size-3.5" aria-hidden />}
              {availabilityLabel(item)}
            </span>
            {item.requiresPrescription && (
              <span className="inline-flex items-center gap-1 font-semibold text-notebook">
                <FileText className="size-3.5" aria-hidden />
                Con receta
              </span>
            )}
            {item.warrantyMonths > 0 && (
              <span className="inline-flex items-center gap-1">
                <ShieldCheck className="size-3.5" aria-hidden />
                Garantía {item.warrantyMonths} {item.warrantyMonths === 1 ? "mes" : "meses"}
              </span>
            )}
            {item.compatibility && <span>Para {item.compatibility}</span>}
          </span>
        </button>

        {verdict.sellable && (
          <div className="flex flex-wrap gap-1.5">
            {item.presentations.map((presentation) => (
              <button
                key={presentation.id}
                type="button"
                onClick={() => onPick(presentation.id)}
                aria-label={`Agregar ${item.name}, ${presentation.name}, ${formatMoney(presentation.priceCents)}`}
                className="flex h-12 items-center gap-2 rounded-lg border border-rule bg-shelf-raised px-3 shadow-lift transition-colors hover:border-rule-strong active:bg-well"
              >
                {!single && <span className="text-sm font-semibold text-ink-mid">{presentation.name}</span>}
                <span className="font-display text-2xl leading-none font-semibold whitespace-nowrap tabular">{formatMoney(presentation.priceCents)}</span>
              </button>
            ))}
          </div>
        )}
      </div>

      {!verdict.sellable && item.alternatives.length > 0 && (
        <p className="mt-1.5 flex flex-wrap items-center gap-x-2 text-sm sm:px-2">
          <span className="font-semibold text-ink-mid">En su lugar:</span>
          {item.alternatives.map((alternative) => (
            <button
              key={alternative.id}
              type="button"
              onClick={() => onSearch(alternative.name)}
              className="h-11 font-semibold text-notebook underline underline-offset-4"
            >
              {alternative.name}
            </button>
          ))}
        </p>
      )}
    </li>
  );
}

export function CatalogShelf(props: CatalogShelfProps) {
  const { searchRef, query, line, brand, lines, items, otherItems, frequent, loading, error, allowWithoutStock, countInSale, onQuery, onSubmit, onLine, onBrand, onPick, onRetry, onMisc } = props;
  const brands = [...new Set(items.map((item) => item.brand).filter(Boolean))].sort();
  const filtered = Boolean(query.trim() || line || brand);

  return (
    <section aria-label="Productos y servicios" className="min-w-0">
      <div className="sticky top-0 z-10 -mx-4 bg-counter/95 px-4 pt-3 pb-1 backdrop-blur-sm sm:-mx-6 sm:px-6">
        <div className="relative">
          <Search className="pointer-events-none absolute top-1/2 left-4 size-5 -translate-y-1/2 text-ink-soft" aria-hidden />
          <input
            ref={searchRef}
            value={query}
            onChange={(event) => onQuery(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                event.preventDefault();
                onSubmit(event.currentTarget.value);
              }
              if (event.key === "Escape") onQuery("");
            }}
            type="search"
            inputMode="search"
            autoComplete="off"
            enterKeyHint="done"
            aria-label="Buscar por nombre, marca, código o modelo"
            placeholder="Buscar o escanear"
            className="h-14 w-full rounded-xl border border-rule-strong bg-shelf-raised pr-12 pl-12 text-lg text-ink shadow-lift outline-none transition-[border-color,box-shadow] placeholder:text-ink-faint focus:border-sign focus:shadow-[0_0_0_4px_var(--sign-wash)] [&::-webkit-search-cancel-button]:hidden"
          />
          {query && (
            <button
              type="button"
              onClick={() => {
                onQuery("");
                searchRef.current?.focus();
              }}
              aria-label="Borrar búsqueda"
              className="absolute top-1/2 right-1.5 grid size-11 -translate-y-1/2 place-items-center rounded-lg text-ink-soft hover:text-ink"
            >
              <X className="size-5" aria-hidden />
            </button>
          )}
        </div>

        {onMisc && (
          <button
            type="button"
            onClick={() => onMisc("")}
            className="mt-1 inline-flex h-11 items-center gap-1.5 rounded-lg px-1 text-sm font-semibold text-notebook underline underline-offset-4"
          >
            <PackagePlus className="size-4" aria-hidden />
            Vender algo no registrado
          </button>
        )}
        {lines.length > 0 && (
          <div className="no-scrollbar mt-1 -mr-4 flex gap-1 overflow-x-auto pr-4 sm:-mr-6 sm:pr-6" role="group" aria-label="Filtrar por línea">
            <Chip selected={line === null} label="Todo" onClick={() => onLine(null)} />
            {lines.map((option) => (
              <Chip key={option} selected={line === option} label={option} onClick={() => onLine(line === option ? null : option)} />
            ))}
          </div>
        )}
        {filtered && (brand || brands.length > 1) && (
          <div className="no-scrollbar -mr-4 flex gap-1 overflow-x-auto pr-4 sm:-mr-6 sm:pr-6" role="group" aria-label="Filtrar por marca">
            {(brand ? [brand] : brands).map((option) => (
              <Chip key={option} selected={brand === option} label={option} onClick={() => onBrand(brand === option ? null : option)} />
            ))}
          </div>
        )}
      </div>

      <div className="mt-3 pb-40 lg:pb-8" aria-busy={loading}>
        {error ? (
          <div role="alert" className="border-y border-dashed border-rule-strong py-8 text-center">
            <p className="text-lg font-semibold">No pudimos cargar los productos</p>
            <p className="mt-1 text-ink-soft">{error}</p>
            <button type="button" onClick={onRetry} className="mt-3 h-11 rounded-lg bg-ink px-5 font-semibold text-counter">
              Reintentar
            </button>
          </div>
        ) : loading && items.length === 0 ? (
          <div className="grid place-items-center py-16">
            <LoaderCircle className="size-7 animate-spin text-ink-soft" aria-label="Cargando productos" />
          </div>
        ) : items.length === 0 ? (
          <div className="border-y border-dashed border-rule-strong py-10 text-center">
            {filtered ? (
              <>
                <p className="text-lg font-semibold">No encontramos “{query || line || brand}”</p>
                <p className="mt-1 text-ink-soft">Prueba con otra palabra, la marca o el modelo.</p>
                {onMisc && query.trim() && (
                  <button
                    type="button"
                    onClick={() => onMisc(query)}
                    className="mt-4 inline-flex h-12 items-center gap-2 rounded-xl bg-ink px-5 font-semibold text-counter"
                  >
                    <PackagePlus className="size-5" aria-hidden />
                    Vender “{query.trim()}” como producto varios
                  </button>
                )}
              </>
            ) : (
              <>
                <p className="font-display text-3xl font-semibold">Tu mostrador está vacío</p>
                <p className="mx-auto mt-1 max-w-sm text-ink-soft">Registra lo que vendes y aparecerá aquí, listo para cobrar.</p>
                <Link href="/productos" className="mt-4 inline-grid h-12 place-items-center rounded-xl bg-ink px-6 font-semibold text-counter">
                  Registrar productos
                </Link>
              </>
            )}
          </div>
        ) : frequent ? (
          <>
            <h2 className="font-mono text-[11px] tracking-[0.12em] text-ink-faint uppercase">Lo que más sale</h2>
            <ul className="mt-2 grid grid-cols-[repeat(auto-fill,minmax(min(100%,10rem),1fr))] gap-2 sm:grid-cols-[repeat(auto-fill,minmax(min(100%,12rem),1fr))]">
              {items.map((item) => (
                <FrequentTag key={item.id} item={item} count={countInSale(item.id)} allowWithoutStock={allowWithoutStock} onPick={() => onPick(item)} />
              ))}
            </ul>
            {otherItems.length > 0 && (
              <>
                <h2 className="mt-6 font-mono text-[11px] tracking-[0.12em] text-ink-faint uppercase">Todos tus productos</h2>
                <ul className="mt-1 divide-y divide-rule-soft">
                  {otherItems.map((item) => (
                    <ProductRow
                      key={item.id}
                      item={item}
                      count={countInSale(item.id)}
                      allowWithoutStock={allowWithoutStock}
                      onPick={(presentationId) => onPick(item, presentationId)}
                      onSearch={onQuery}
                    />
                  ))}
                </ul>
              </>
            )}
          </>
        ) : (
          <>
            <h2 className="font-display text-[15px] font-semibold text-ink">
              {filtered ? `${items.length} ${items.length === 1 ? "resultado" : "resultados"}` : "Tus productos"}
            </h2>
            <ul className="mt-1 divide-y divide-rule-soft">
              {items.map((item) => (
                <ProductRow
                  key={item.id}
                  item={item}
                  count={countInSale(item.id)}
                  allowWithoutStock={allowWithoutStock}
                  onPick={(presentationId) => onPick(item, presentationId)}
                  onSearch={onQuery}
                />
              ))}
            </ul>
          </>
        )}
      </div>
    </section>
  );
}
