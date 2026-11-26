"use client";

import { Minus, Plus, Trash2 } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import { useState } from "react";
import { exceedsStock, formatQuantity, lineTotal, saleTotal, type CounterLine } from "@/domain/counter";
import { formatMoney, parseMoney } from "@/domain/money";

interface SaleTapeProps {
  lines: CounterLine[];
  tradeName: string;
  canDiscount: boolean;
  onChange: (key: string, direction: 1 | -1) => void;
  onPrice: (key: string, unitPriceCents: number) => void;
  onClear: () => void;
  /** "Desde 12 u.: S/ 4.50" when a line is close to a cheaper price by quantity. */
  hintFor?: (line: CounterLine) => string | null;
}

function PriceEditor({ line, onPrice, onDone }: { line: CounterLine; onPrice: (cents: number) => void; onDone: () => void }) {
  const [text, setText] = useState((line.unitPriceCents / 100).toFixed(2));
  const cents = parseMoney(text);
  const valid = cents !== null && cents <= line.listPriceCents;
  return (
    <form
      className="mt-1.5 flex items-center gap-2"
      onSubmit={(event) => {
        event.preventDefault();
        if (!valid) return;
        onPrice(cents);
        onDone();
      }}
    >
      <label className="sr-only" htmlFor={`price-${line.key}`}>
        Nuevo precio de {line.item.name}
      </label>
      <input
        id={`price-${line.key}`}
        autoFocus
        value={text}
        onChange={(event) => setText(event.target.value.replace(/[^\d.,]/g, ""))}
        onFocus={(event) => event.target.select()}
        inputMode="decimal"
        autoComplete="off"
        className="h-11 w-24 rounded-lg border border-paper-rule bg-transparent px-2 font-mono outline-none focus:border-paper-notebook"
      />
      <button type="submit" disabled={!valid} className="h-11 rounded-lg bg-paper-ink px-3 text-sm font-semibold text-paper disabled:opacity-35">
        Aplicar
      </button>
      <button type="button" onClick={onDone} className="h-11 px-2 text-sm font-medium text-paper-ink-soft underline underline-offset-4">
        Cancelar
      </button>
    </form>
  );
}

/** The sale in progress: a thermal strip that grows with each product. */
export function SaleTape({ lines, tradeName, canDiscount, onChange, onPrice, onClear, hintFor }: SaleTapeProps) {
  const [editing, setEditing] = useState<string | null>(null);

  return (
    <div className="paper-shadow flex min-h-0 flex-col">
      <div className="torn-paper flex min-h-0 flex-col px-4 pt-6 pb-6">
        <div className="flex items-baseline justify-between gap-3 font-mono text-xs text-paper-ink-soft">
          <span className="truncate">{tradeName.toUpperCase()}</span>
          <span className="shrink-0">VENTA EN CURSO</span>
        </div>
        <div className="dashed-rule mt-3 shrink-0" />

        {lines.length === 0 ? (
          <div className="py-8 text-center">
            <p className="font-display text-3xl leading-none font-semibold">Empieza aquí</p>
            <p className="mx-auto mt-2 max-w-56 text-sm text-paper-ink-soft">Toca un producto o escanéalo. Aparecerá en esta tira.</p>
          </div>
        ) : (
          <ul className="no-scrollbar mt-1 min-h-0 flex-1 overflow-y-auto">
            <AnimatePresence initial={false}>
              {lines.map((line) => {
                const discounted = line.unitPriceCents < line.listPriceCents;
                // The normal price is struck through, and said in words, whenever the line costs less than it.
                const below = line.unitPriceCents < line.normalPriceCents;
                const struck = discounted ? line.listPriceCents : line.normalPriceCents;
                const hint = hintFor?.(line) ?? null;
                const short = exceedsStock(lines, line);
                const details = [line.misc ? "Producto varios" : null, line.item.presentations.length > 1 ? line.presentationName : null, line.variantName, line.serial]
                  .filter(Boolean)
                  .join(" · ");
                return (
                  <motion.li
                    key={line.key}
                    layout="position"
                    initial={{ opacity: 0, height: 0 }}
                    animate={{ opacity: 1, height: "auto" }}
                    exit={{ opacity: 0, height: 0 }}
                    transition={{ duration: 0.16, ease: "easeOut" }}
                    className="overflow-hidden"
                  >
                    <div className="border-b border-dotted border-paper-rule py-2.5">
                      <div className="flex items-start justify-between gap-3">
                        <p className="min-w-0 text-[0.9375rem] leading-snug font-semibold">{line.item.name}</p>
                        <p className="font-mono text-[0.9375rem] font-medium whitespace-nowrap tabular">{formatMoney(lineTotal(line))}</p>
                      </div>
                      {details && <p className="mt-0.5 text-sm text-paper-ink-soft">{details}</p>}
                      {short && <p className="mt-0.5 text-sm font-semibold text-paper-notebook">Quedará por regularizar</p>}
                      {line.priceLabel && (
                        <p className="mt-0.5 text-sm font-semibold text-paper-stamp">
                          {line.priceLabel}
                          <span className="sr-only">. Precio normal {formatMoney(line.normalPriceCents)}</span>
                        </p>
                      )}
                      {hint && <p className="mt-0.5 text-sm text-paper-ink-soft">{hint}</p>}

                      {editing === line.key ? (
                        <PriceEditor line={line} onPrice={(cents) => onPrice(line.key, cents)} onDone={() => setEditing(null)} />
                      ) : (
                        <div className="mt-1 flex items-center justify-between gap-2">
                          {canDiscount && !line.misc ? (
                            <button
                              type="button"
                              onClick={() => setEditing(line.key)}
                              aria-label={`Cambiar precio de ${line.item.name}`}
                              className="-ml-1 h-11 rounded-lg px-1 text-left font-mono text-xs text-paper-ink-soft underline decoration-dotted underline-offset-4 tabular"
                            >
                              {below && <s className="mr-1">{formatMoney(struck)}</s>}
                              {formatMoney(line.unitPriceCents)} c/u
                            </button>
                          ) : (
                            <span className="font-mono text-xs text-paper-ink-soft tabular">
                              {below && <s className="mr-1">{formatMoney(struck)}</s>}
                              {formatMoney(line.unitPriceCents)} c/u
                            </span>
                          )}
                          <span className="flex items-center rounded-lg border border-paper-rule">
                            <button
                              type="button"
                              onClick={() => onChange(line.key, -1)}
                              aria-label={`Quitar uno de ${line.item.name}`}
                              className="grid size-11 place-items-center rounded-l-lg transition-colors hover:bg-black/5 active:bg-black/10"
                            >
                              {line.quantity <= 1000 ? <Trash2 className="size-4" aria-hidden /> : <Minus className="size-4" aria-hidden />}
                            </button>
                            <span className="min-w-12 px-1 text-center font-mono text-sm font-semibold whitespace-nowrap tabular" aria-live="polite">
                              {line.item.unit === "UNIT" ? line.quantity / 1000 : formatQuantity(line.quantity, line.item.unit)}
                            </span>
                            <button
                              type="button"
                              disabled={Boolean(line.serial)}
                              onClick={() => onChange(line.key, 1)}
                              aria-label={`Sumar uno de ${line.item.name}`}
                              className="grid size-11 place-items-center rounded-r-lg transition-colors hover:bg-black/5 active:bg-black/10 disabled:opacity-30"
                            >
                              <Plus className="size-4" aria-hidden />
                            </button>
                          </span>
                        </div>
                      )}
                    </div>
                  </motion.li>
                );
              })}
            </AnimatePresence>
          </ul>
        )}

        {lines.length > 0 && (
          <div className="mt-2 flex shrink-0 items-end justify-between gap-3">
            <button type="button" onClick={onClear} className="-ml-2 h-11 rounded-lg px-2 text-sm font-medium text-paper-ink-soft underline underline-offset-4">
              Vaciar
            </button>
            <p className="font-display text-5xl leading-none font-semibold whitespace-nowrap tabular">{formatMoney(saleTotal(lines))}</p>
          </div>
        )}
      </div>
    </div>
  );
}
