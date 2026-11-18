"use client";

import { Minus, Plus, Trash2 } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import { formatMoney, saleTotal, type SaleLine } from "@/domain/sale";

interface SaleStripProps {
  lines: SaleLine[];
  tradeName: string;
  onChange: (lineId: string, delta: number) => void;
  onClear: () => void;
}

/** The sale in progress, drawn as a thermal strip that grows with each item. */
export function SaleStrip({ lines, tradeName, onChange, onClear }: SaleStripProps) {
  const total = saleTotal(lines);
  const units = lines.reduce((count, line) => count + line.quantity, 0);

  return (
    <div className="paper-shadow">
      <div className="torn-paper px-4 pt-6 pb-7">
        <div className="flex items-baseline justify-between gap-3 font-mono text-xs text-paper-ink-soft">
          <span className="truncate">{tradeName.toUpperCase()}</span>
          <span className="shrink-0">VENTA EN CURSO</span>
        </div>
        <div className="dashed-rule mt-3" />

        {lines.length === 0 ? (
          <div className="py-9 text-center">
            <p className="font-display text-3xl leading-none font-extrabold uppercase">Tira vacía</p>
            <p className="mx-auto mt-2 max-w-52 text-sm text-paper-ink-soft">
              Toca un producto o servicio y aparecerá aquí.
            </p>
          </div>
        ) : (
          <ul className="mt-1">
            <AnimatePresence initial={false}>
              {lines.map((line) => (
                <motion.li
                  key={line.lineId}
                  layout="position"
                  initial={{ opacity: 0, height: 0 }}
                  animate={{ opacity: 1, height: "auto" }}
                  exit={{ opacity: 0, height: 0 }}
                  transition={{ duration: 0.16, ease: "easeOut" }}
                  className="overflow-hidden"
                >
                  <div className="border-b border-dotted border-paper-rule py-2.5">
                    <div className="flex items-start justify-between gap-3">
                      <p className="min-w-0 text-[0.9375rem] leading-snug font-semibold">{line.name}</p>
                      <p className="font-mono text-[0.9375rem] font-medium whitespace-nowrap tabular">
                        {formatMoney(line.unitPriceCents * line.quantity)}
                      </p>
                    </div>
                    {line.detail && <p className="mt-0.5 text-sm text-paper-ink-soft">{line.detail}</p>}
                    <div className="mt-1.5 flex items-center justify-between">
                      <span className="font-mono text-xs text-paper-ink-soft tabular">
                        {formatMoney(line.unitPriceCents)} c/u
                      </span>
                      <span className="flex items-center rounded-lg border border-paper-rule">
                        <button
                          type="button"
                          onClick={() => onChange(line.lineId, -1)}
                          aria-label={line.quantity === 1 ? `Quitar ${line.name}` : `Restar uno de ${line.name}`}
                          className="grid size-11 place-items-center rounded-l-lg transition-colors hover:bg-black/5 active:bg-black/10"
                        >
                          {line.quantity === 1 ? (
                            <Trash2 className="size-4" aria-hidden />
                          ) : (
                            <Minus className="size-4" aria-hidden />
                          )}
                        </button>
                        <span className="min-w-8 text-center font-mono font-semibold tabular" aria-live="polite">
                          {line.quantity}
                        </span>
                        <button
                          type="button"
                          onClick={() => onChange(line.lineId, 1)}
                          aria-label={`Sumar uno de ${line.name}`}
                          className="grid size-11 place-items-center rounded-r-lg transition-colors hover:bg-black/5 active:bg-black/10"
                        >
                          <Plus className="size-4" aria-hidden />
                        </button>
                      </span>
                    </div>
                  </div>
                </motion.li>
              ))}
            </AnimatePresence>
          </ul>
        )}

        <div className="mt-3 flex flex-wrap items-end justify-between gap-x-3 gap-y-1">
          <div>
            <p className="font-mono text-xs text-paper-ink-soft">
              TOTAL · {units} {units === 1 ? "ÍTEM" : "ÍTEMS"}
            </p>
            {lines.length > 0 && (
              <button
                type="button"
                onClick={onClear}
                className="-ml-2 h-11 rounded-lg px-2 text-sm font-medium text-paper-ink-soft underline underline-offset-4"
              >
                Vaciar venta
              </button>
            )}
          </div>
          <p className="ml-auto font-display text-5xl leading-none font-black whitespace-nowrap tabular">{formatMoney(total)}</p>
        </div>
      </div>
    </div>
  );
}
