"use client";

import { useState } from "react";
import { FormProblem, controlClass } from "@/components/inventory/controls";
import { receiveDraft, receiveProblem, toReceiveInput, units, type ReceiveRow } from "@/domain/transfers";
import { api, errorMessage, type Transfer } from "@/lib/api";

/** What arrived, line by line. Everything starts as arrived; only what came short needs a change and a reason. */
export function TransferReceive({ businessId, transfer, onDone }: { businessId: string; transfer: Transfer; onDone: (next: Transfer) => void }) {
  const [rows, setRows] = useState<ReceiveRow[]>(() => receiveDraft(transfer));
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const problem = receiveProblem(rows);
  const change = (index: number, patch: Partial<ReceiveRow>) => setRows(rows.map((row, position) => (position === index ? { ...row, ...patch } : row)));

  const confirm = async () => {
    if (problem) return;
    setBusy(true);
    setFailure(null);
    try {
      onDone(await api.receiveTransfer(businessId, transfer.id, toReceiveInput(rows)));
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section aria-labelledby="receive-title" className="space-y-3">
      <h3 id="receive-title" className="font-semibold">
        ¿Qué llegó?
      </h3>
      <ul className="divide-y divide-rule border-y border-rule">
        {rows.map((row, index) => {
          const serial = row.serials.length > 0;
          const arrived = serial ? row.arrivedSerials.length * 1000 : null;
          const short = serial ? (arrived ?? 0) < row.sent : row.received.trim() !== "" && Number(row.received.replace(",", ".")) * 1000 < row.sent;
          return (
            <li key={row.lineId} className="space-y-2 py-3">
              <div className="flex items-center justify-between gap-3">
                <span className="min-w-0">
                  <span className="block font-medium break-words">{row.name}</span>
                  <span className="block text-sm text-ink-soft">Enviado: {units(row.sent)}</span>
                </span>
                {!serial && (
                  <label className="flex shrink-0 items-center gap-2 text-sm">
                    Llegó
                    <input
                      inputMode="decimal"
                      value={row.received}
                      aria-label={`Cuánto llegó de ${row.name}`}
                      onChange={(event) => change(index, { received: event.target.value.replace(/[^\d.,]/g, "") })}
                      className={`${controlClass} h-11 max-w-24 text-right tabular`}
                    />
                  </label>
                )}
              </div>
              {serial && (
                <fieldset>
                  <legend className="text-sm text-ink-soft">Marca las que llegaron</legend>
                  <div className="mt-1 flex flex-wrap gap-2">
                    {row.serials.map((number) => {
                      const on = row.arrivedSerials.includes(number);
                      return (
                        <button
                          key={number}
                          type="button"
                          aria-pressed={on}
                          onClick={() =>
                            change(index, { arrivedSerials: on ? row.arrivedSerials.filter((item) => item !== number) : [...row.arrivedSerials, number] })
                          }
                          className={`h-11 rounded-lg border px-3 font-mono text-sm ${on ? "border-ink bg-ink text-counter" : "border-rule-strong text-ink-mid line-through"}`}
                        >
                          {number}
                        </button>
                      );
                    })}
                  </div>
                </fieldset>
              )}
              {short && (
                <label className="block text-sm font-semibold">
                  ¿Por qué llegó menos?
                  <input
                    value={row.reason}
                    maxLength={120}
                    placeholder="Se rompió, faltó en la caja…"
                    onChange={(event) => change(index, { reason: event.target.value })}
                    className={`${controlClass} mt-1`}
                  />
                </label>
              )}
            </li>
          );
        })}
      </ul>
      {problem && <p className="text-sm font-semibold text-danger">{problem}</p>}
      <FormProblem message={failure} />
      <button
        type="button"
        disabled={busy || problem !== null}
        onClick={() => void confirm()}
        className="h-[52px] w-full rounded-xl bg-sign text-lg font-semibold text-on-sign disabled:opacity-50"
      >
        {busy ? "Guardando…" : "Confirmar lo que llegó"}
      </button>
    </section>
  );
}
