"use client";

import { useMemo, useState } from "react";
import { daySummary, formatMoney, heroAmountClass, type CompletedSale, type PaymentMethod } from "@/domain/sale";
import { clearTrials, readTrials, type Trial } from "@/state/use-counter";
import { methodLabel } from "./receipt-sheet";
import { Sheet } from "./sheet";

interface DaySheetProps {
  open: boolean;
  sales: CompletedSale[];
  onClose: () => void;
  onReset: () => void;
  trialsVersion: number;
}

const TARGET_SECONDS = 60;
const methods: PaymentMethod[] = ["cash", "yape", "plin", "credit"];
const timeFormat = new Intl.DateTimeFormat("es-PE", { timeStyle: "short", timeZone: "America/Lima" });

function trialsToCsv(trials: Trial[]): string {
  const rows = trials.map((trial, index) =>
    [trials.length - index, trial.businessName, trial.seconds, trial.taps, methodLabel[trial.method], trial.finishedAt].join(";"),
  );
  return ["prueba;negocio;segundos;toques;pago;fecha", ...rows].join("\n");
}

export function DaySheet({ open, sales, onClose, onReset, trialsVersion }: DaySheetProps) {
  return (
    <Sheet open={open} title="Hoy en el negocio" onClose={onClose}>
      {open && <DayBody key={trialsVersion} sales={sales} onReset={onReset} />}
    </Sheet>
  );
}

function DayBody({ sales, onReset }: { sales: CompletedSale[]; onReset: () => void }) {
  const summary = useMemo(() => daySummary(sales), [sales]);
  const [trials, setTrials] = useState<Trial[]>(() => readTrials());
  const [confirmingReset, setConfirmingReset] = useState(false);
  const [copied, setCopied] = useState<"done" | "failed" | null>(null);
  const passed = trials.filter((trial) => trial.seconds <= TARGET_SECONDS).length;

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(trialsToCsv(trials));
      setCopied("done");
    } catch {
      setCopied("failed");
    }
  };

  return (
    <div className="px-5 pt-4 pb-8">
      <p className="font-mono text-xs text-ink-soft">
        {summary.count} {summary.count === 1 ? "VENTA" : "VENTAS"} · VENDIDO
      </p>
      <p className={`font-display leading-[0.95] font-black whitespace-nowrap tabular ${heroAmountClass(summary.soldCents)}`}>{formatMoney(summary.soldCents)}</p>
      <p className="mt-2 text-lg">
        Ganancia estimada <strong className="font-mono tabular">{formatMoney(summary.profitCents)}</strong>
      </p>

      <h3 className="mt-6 font-display text-2xl font-extrabold text-ink-mid uppercase">Para cuadrar la caja</h3>
      <dl className="mt-1 divide-y divide-rule-soft">
        {methods.map((method) => (
          <div key={method} className={`flex h-12 items-center justify-between ${method === "credit" ? "text-notebook" : ""}`}>
            <dt className="font-semibold">{method === "credit" ? "Fiado (por cobrar)" : methodLabel[method]}</dt>
            <dd className="font-mono font-medium tabular">{formatMoney(summary.byMethod[method])}</dd>
          </div>
        ))}
      </dl>

      {sales.length > 0 && (
        <>
          <h3 className="mt-6 font-display text-2xl font-extrabold text-ink-mid uppercase">Últimas ventas</h3>
          <ul className="mt-1 divide-y divide-rule-soft">
            {sales.slice(0, 6).map((sale) => (
              <li key={sale.id} className="flex items-center justify-between gap-3 py-2.5">
                <span className="min-w-0">
                  <span className="block truncate font-medium">{sale.lines.map((line) => line.name).join(", ")}</span>
                  <span className="text-sm text-ink-soft">
                    {timeFormat.format(new Date(sale.soldAt))} · {methodLabel[sale.payment.method]}
                  </span>
                </span>
                <span className="font-mono font-medium tabular">{formatMoney(sale.totalCents)}</span>
              </li>
            ))}
          </ul>
        </>
      )}

      <section className="mt-7 rounded-xl border border-dashed border-rule-strong p-4">
        <h3 className="font-display text-2xl font-extrabold uppercase">Resultados de la prueba</h3>
        {trials.length === 0 ? (
          <p className="mt-1 text-sm text-ink-soft">
            Se guarda el tiempo y los toques de la primera venta cada vez que alguien entra a un negocio.
          </p>
        ) : (
          <>
            <p className="mt-1 text-sm text-ink-mid">
              {passed} de {trials.length} {trials.length === 1 ? "prueba cumplió" : "pruebas cumplieron"} la meta de {TARGET_SECONDS} segundos.
            </p>
            <ul className="mt-2 divide-y divide-rule-soft">
              {trials.map((trial, index) => (
                <li key={trial.id} className="flex h-11 items-center justify-between gap-3 text-sm">
                  <span className="truncate">
                    #{trials.length - index} {trial.businessName}
                  </span>
                  <span className={`font-mono whitespace-nowrap tabular ${trial.seconds <= TARGET_SECONDS ? "text-stamp" : "text-danger"}`}>
                    {trial.seconds} s · {trial.taps} toques
                  </span>
                </li>
              ))}
            </ul>
            <div className="mt-2 flex flex-wrap gap-x-4">
              <button type="button" onClick={copy} className="h-11 font-semibold text-notebook underline underline-offset-4">
                Copiar resultados
              </button>
              <button
                type="button"
                onClick={() => {
                  clearTrials();
                  setTrials([]);
                }}
                className="h-11 font-semibold text-ink-soft underline underline-offset-4"
              >
                Borrar resultados
              </button>
            </div>
            <p className="text-sm font-medium" aria-live="polite">
              {copied === "done" && <span className="text-stamp">Copiado.</span>}
              {copied === "failed" && <span className="text-danger">Tu navegador no permitió copiar. Anótalos a mano.</span>}
            </p>
          </>
        )}
      </section>

      <div className="mt-5">
        {confirmingReset ? (
          <div className="rounded-xl bg-warn-wash p-3">
            <p className="font-semibold">¿Borrar las ventas de este negocio y volver al stock inicial?</p>
            <div className="mt-2 flex gap-2">
              <button
                type="button"
                onClick={() => {
                  onReset();
                  setConfirmingReset(false);
                }}
                className="h-11 rounded-lg bg-ink px-4 font-bold text-counter"
              >
                Sí, reiniciar
              </button>
              <button type="button" onClick={() => setConfirmingReset(false)} className="h-11 rounded-lg px-4 font-semibold">
                Cancelar
              </button>
            </div>
          </div>
        ) : (
          <button
            type="button"
            onClick={() => setConfirmingReset(true)}
            className="h-11 font-semibold text-ink-soft underline underline-offset-4"
          >
            Reiniciar datos de ejemplo
          </button>
        )}
      </div>
    </div>
  );
}
