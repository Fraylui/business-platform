"use client";

import { Minus, Plus } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { Chips, FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { methodLabel, PAYMENT_METHODS } from "@/domain/counter";
import { formatMoney } from "@/domain/money";
import { canVoid, returnableUnits, returnPreview } from "@/domain/returns";
import { api, errorMessage, newIdempotencyKey, type PaymentMethod, type Sale } from "@/lib/api";

type Destination = "SHELF" | "DAMAGED";

interface ReturnPanelProps {
  businessId: string;
  sale: Sale;
  today: string;
  canUndo: boolean;
  onDone: (message: string) => void;
}

const dayAndTime = new Intl.DateTimeFormat("es-PE", { dateStyle: "medium", timeStyle: "short", timeZone: "America/Lima" });

/** Undo a sale without ever editing it: void it the same day, or return some of what it took. */
export function ReturnPanel({ businessId, sale, today, canUndo, onDone }: ReturnPanelProps) {
  const [mode, setMode] = useState<"idle" | "void" | "return">("idle");
  const [done, setDone] = useState(false);
  const left = returnableUnits(sale);
  const anythingLeft = [...left.values()].some((units) => units > 0);

  return (
    <div className="space-y-3">
      {sale.voided && <p className="rounded-xl bg-danger/10 px-4 py-3 font-semibold text-danger">Venta anulada</p>}
      {(sale.returns ?? []).length > 0 && (
        <section aria-label="Devoluciones de esta venta" className="space-y-2">
          <h3 className="font-semibold">{sale.voided ? "Anulación" : "Devoluciones"}</h3>
          <ul className="space-y-2 text-sm">
            {(sale.returns ?? []).map((item) => (
              <li key={item.id} className="rounded-lg bg-shelf px-3 py-2">
                <p className="flex justify-between gap-3 font-semibold">
                  <span>
                    {item.code} · {item.kind === "VOID" ? "anulación" : "devolución"}
                  </span>
                  <span className="tabular">{formatMoney(item.totalCents)}</span>
                </p>
                <p className="text-ink-soft">
                  {dayAndTime.format(new Date(item.recordedAt))}
                  {item.recordedByName ? ` · ${item.recordedByName}` : ""} · {item.reason}
                </p>
                <p className="text-ink-soft">
                  {item.creditCents > 0 ? `Bajó la deuda ${formatMoney(item.creditCents)}. ` : ""}
                  {item.refundCents > 0 ? `Se devolvió ${formatMoney(item.refundCents)} por ${methodLabel(item.refundMethod as PaymentMethod)}.` : ""}
                </p>
                <p className="text-ink-soft">
                  {item.lines.map((line) => `${line.quantity / 1000} × ${line.productName}${line.destination === "DAMAGED" ? " (dañado)" : ""}`).join(", ")}
                </p>
              </li>
            ))}
          </ul>
        </section>
      )}

      {done && (
        <Link href="/" className="inline-flex h-12 items-center rounded-xl bg-ink px-4 font-semibold text-counter">
          Vender el cambio
        </Link>
      )}

      {canUndo && !sale.voided && mode === "idle" && !done && (
        <div className="flex flex-wrap gap-2">
          {canVoid(sale, today) && (
            <button type="button" onClick={() => setMode("void")} className="h-12 rounded-xl border border-danger px-4 font-semibold text-danger">
              Anular venta
            </button>
          )}
          {anythingLeft && (
            <button type="button" onClick={() => setMode("return")} className="h-12 rounded-xl border border-rule-strong px-4 font-semibold">
              Devolver o cambiar
            </button>
          )}
        </div>
      )}

      {mode === "void" && (
        <VoidForm
          businessId={businessId}
          sale={sale}
          onCancel={() => setMode("idle")}
          onDone={() => {
            setMode("idle");
            onDone("Venta anulada");
          }}
        />
      )}
      {mode === "return" && (
        <ReturnForm
          businessId={businessId}
          sale={sale}
          left={left}
          onCancel={() => setMode("idle")}
          onDone={(message) => {
            setMode("idle");
            setDone(true);
            onDone(message);
          }}
        />
      )}
    </div>
  );
}

function VoidForm({ businessId, sale, onCancel, onDone }: { businessId: string; sale: Sale; onCancel: () => void; onDone: () => void }) {
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  const preview = returnPreview(sale, new Map(sale.lines.map((line) => [line.id, line.quantity / 1000])));

  return (
    <form
      aria-label="Anular venta"
      className="space-y-3 rounded-xl border-2 border-danger p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        if (!reason.trim()) {
          setProblem("Escribe por qué se anula.");
          return;
        }
        setBusy(true);
        setProblem(null);
        try {
          await api.voidSale(businessId, sale.id, reason.trim(), key);
          onDone();
        } catch (failure) {
          setProblem(errorMessage(failure));
        } finally {
          setBusy(false);
        }
      }}
    >
      <p className="font-semibold">Todo vuelve al estante y se devuelve {formatMoney(preview.totalCents)}.</p>
      <p className="text-sm text-ink-soft">
        {preview.creditCents > 0 ? `${formatMoney(preview.creditCents)} baja de la deuda del cliente. ` : ""}
        {preview.refundCents > 0 ? `${formatMoney(preview.refundCents)} se devuelve por ${methodLabel(sale.payment.method)}.` : ""}
      </p>
      <TextField label="¿Por qué se anula?" value={reason} onChange={(event) => setReason(event.target.value)} maxLength={200} autoFocus />
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Anulando">
        Anular venta
      </PrimaryButton>
      <button type="button" onClick={onCancel} className="h-11 w-full font-semibold underline underline-offset-4">
        Cancelar
      </button>
    </form>
  );
}

interface Choice {
  units: number;
  destination: Destination;
  serials: string[];
}

function ReturnForm(props: { businessId: string; sale: Sale; left: Map<string, number>; onCancel: () => void; onDone: (message: string) => void }) {
  const { businessId, sale, left, onCancel, onDone } = props;
  const [choices, setChoices] = useState<Record<string, Choice>>({});
  const [reason, setReason] = useState("");
  const [method, setMethod] = useState<PaymentMethod>(sale.payment.method);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  const units = new Map(Object.entries(choices).map(([lineId, choice]) => [lineId, choice.units]));
  const preview = returnPreview(sale, units);
  const choose = (lineId: string, patch: Partial<Choice>) =>
    setChoices((current) => ({ ...current, [lineId]: { ...(current[lineId] ?? { units: 0, destination: "SHELF", serials: [] }), ...patch } }));

  return (
    <form
      aria-label="Devolver productos"
      className="space-y-4 rounded-xl border border-rule bg-shelf-raised shadow-lift p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        const lines = Object.entries(choices)
          .filter(([, choice]) => choice.units > 0)
          .map(([saleLineId, choice]) => ({
            saleLineId,
            quantity: choice.units * 1000,
            destination: choice.destination,
            serials: choice.serials.length > 0 ? choice.serials : undefined,
          }));
        if (lines.length === 0) {
          setProblem("Elige qué se devuelve.");
          return;
        }
        if (!reason.trim()) {
          setProblem("Escribe el motivo de la devolución.");
          return;
        }
        setBusy(true);
        setProblem(null);
        try {
          const result = await api.returnSale(
            businessId,
            sale.id,
            { reason: reason.trim(), lines, refund: preview.refundCents > 0 ? { method } : undefined },
            key,
          );
          onDone(`Devolución ${result.code} registrada`);
        } catch (failure) {
          setProblem(errorMessage(failure));
        } finally {
          setBusy(false);
        }
      }}
    >
      <p className="font-semibold">¿Qué devuelve el cliente?</p>
      <ul className="space-y-3">
        {sale.lines.map((line) => {
          const max = left.get(line.id) ?? 0;
          if (max <= 0) return null;
          const choice = choices[line.id] ?? { units: 0, destination: "SHELF" as Destination, serials: [] };
          const bySerial = line.serials.length > 0;
          return (
            <li key={line.id} className="space-y-2 rounded-lg bg-shelf p-3">
              <div className="flex items-center justify-between gap-3">
                <span className="min-w-0 font-semibold break-words">{line.productName}</span>
                {!bySerial && (
                  <span className="flex shrink-0 items-center rounded-lg border border-rule">
                    <button
                      type="button"
                      aria-label={`Uno menos de ${line.productName}`}
                      disabled={choice.units <= 0}
                      onClick={() => choose(line.id, { units: choice.units - 1 })}
                      className="grid size-11 place-items-center disabled:opacity-30"
                    >
                      <Minus className="size-4" aria-hidden />
                    </button>
                    <span className="min-w-10 text-center font-mono font-semibold tabular" aria-live="polite">
                      {choice.units}
                    </span>
                    <button
                      type="button"
                      aria-label={`Uno más de ${line.productName}`}
                      disabled={choice.units >= max}
                      onClick={() => choose(line.id, { units: choice.units + 1 })}
                      className="grid size-11 place-items-center disabled:opacity-30"
                    >
                      <Plus className="size-4" aria-hidden />
                    </button>
                  </span>
                )}
              </div>
              {bySerial && (
                <div className="flex flex-wrap gap-2">
                  {line.serials.map((serial) => {
                    const checked = choice.serials.includes(serial);
                    return (
                      <label key={serial} className="flex min-h-11 items-center gap-2 rounded-lg border border-rule px-3 font-mono text-sm">
                        <input
                          type="checkbox"
                          checked={checked}
                          onChange={(event) => {
                            const serials = event.target.checked ? [...choice.serials, serial] : choice.serials.filter((item) => item !== serial);
                            choose(line.id, { serials, units: serials.length });
                          }}
                          className="size-5 accent-[var(--sign)]"
                        />
                        {serial}
                      </label>
                    );
                  })}
                </div>
              )}
              {choice.units > 0 && (
                <Chips
                  legend="¿Cómo está?"
                  options={[
                    { value: "SHELF", label: "Vuelve al estante" },
                    { value: "DAMAGED", label: "Está dañado" },
                  ]}
                  value={choice.destination}
                  onChange={(destination) => choose(line.id, { destination })}
                />
              )}
            </li>
          );
        })}
      </ul>
      <TextField label="Motivo" value={reason} onChange={(event) => setReason(event.target.value)} maxLength={200} placeholder="Ej.: talla equivocada" />
      {preview.totalCents > 0 && (
        <div className="rounded-lg bg-shelf p-3">
          <p className="flex justify-between font-semibold">
            <span>Se devuelve</span>
            <span className="tabular">{formatMoney(preview.totalCents)}</span>
          </p>
          {preview.creditCents > 0 && <p className="text-sm text-ink-soft">{formatMoney(preview.creditCents)} baja de la deuda del cliente.</p>}
          {preview.refundCents > 0 && (
            <div className="mt-2">
              <Chips
                legend={`¿Cómo se le devuelven ${formatMoney(preview.refundCents)}?`}
                options={PAYMENT_METHODS.map((option) => ({ value: option.id, label: option.label }))}
                value={method}
                onChange={setMethod}
              />
            </div>
          )}
        </div>
      )}
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        Registrar devolución
      </PrimaryButton>
      <button type="button" onClick={onCancel} className="h-11 w-full font-semibold underline underline-offset-4">
        Cancelar
      </button>
    </form>
  );
}
