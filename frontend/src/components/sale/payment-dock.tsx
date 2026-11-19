"use client";

import { LoaderCircle } from "lucide-react";
import { useState } from "react";
import { billsFor, methodLabel, PAYMENT_METHODS, type PaymentChoice } from "@/domain/counter";
import { formatMoney, parseMoney } from "@/domain/money";
import type { PaymentMethod } from "@/lib/api";

const MAIN_METHODS: PaymentMethod[] = ["CASH", "YAPE", "PLIN"];

interface PaymentDockProps {
  totalCents: number;
  payment: PaymentChoice;
  typed: string;
  busy: boolean;
  onPayment: (payment: PaymentChoice) => void;
  onTyped: (typed: string) => void;
  onCharge: () => void;
}

/** Everything needed to charge stays in one place, with the usual payment already chosen. */
export function PaymentDock({ totalCents, payment, typed, busy, onPayment, onTyped, onCharge }: PaymentDockProps) {
  const [othersOpen, setOthersOpen] = useState(false);
  const showOthers = othersOpen || !MAIN_METHODS.includes(payment.method);
  const cash = payment.method === "CASH";
  const wallet = payment.method === "YAPE" || payment.method === "PLIN";
  const typedCents = typed ? parseMoney(typed) : null;
  const tendered = typed ? typedCents : payment.tenderedCents;
  const short = cash && tendered !== null && tendered < totalCents;
  const change = cash && tendered !== null && tendered > totalCents ? tendered - totalCents : 0;
  const invalid = cash && typed !== "" && typedCents === null;

  const setTendered = (tenderedCents: number | null) => {
    onTyped("");
    onPayment({ ...payment, tenderedCents });
  };

  return (
    <div className="mt-3">
      <div role="radiogroup" aria-label="Cómo paga" className="grid grid-cols-4 gap-1.5">
        {PAYMENT_METHODS.filter((option) => MAIN_METHODS.includes(option.id) || showOthers).map((option) => {
          const selected = payment.method === option.id;
          return (
            <button
              key={option.id}
              type="button"
              role="radio"
              aria-checked={selected}
              onClick={() => onPayment({ method: option.id, tenderedCents: null, walletConfirmed: false })}
              className={`h-12 min-w-0 rounded-lg border px-1 text-[0.8125rem] font-bold transition-colors ${
                MAIN_METHODS.includes(option.id) ? "" : "col-span-2"
              } ${selected ? "border-ink bg-ink text-counter" : "border-rule bg-shelf-raised text-ink-mid shadow-lift hover:border-rule-strong"}`}
            >
              {option.label}
            </button>
          );
        })}
        {!showOthers && (
          <button
            type="button"
            onClick={() => setOthersOpen(true)}
            className="h-12 rounded-lg border border-rule bg-shelf-raised text-[0.8125rem] font-bold text-ink-mid shadow-lift transition-colors hover:border-rule-strong"
          >
            Otro
          </button>
        )}
      </div>

      {cash && (
        <div className="mt-2">
          <div className="grid auto-cols-fr grid-flow-col gap-1.5" role="group" aria-label="Con cuánto paga">
            <button
              type="button"
              aria-pressed={!typed && payment.tenderedCents === null}
              onClick={() => setTendered(null)}
              className={`h-12 rounded-lg border text-sm font-bold transition-colors ${
                !typed && payment.tenderedCents === null ? "border-stamp bg-stamp-wash text-stamp" : "border-rule bg-shelf-raised shadow-lift"
              }`}
            >
              Exacto
            </button>
            {billsFor(totalCents).map((bill) => (
              <button
                key={bill}
                type="button"
                aria-pressed={!typed && payment.tenderedCents === bill}
                onClick={() => setTendered(bill)}
                className={`h-12 rounded-lg border font-display text-2xl leading-none font-black whitespace-nowrap transition-colors tabular ${
                  !typed && payment.tenderedCents === bill ? "border-stamp bg-stamp-wash text-stamp" : "border-rule bg-shelf-raised shadow-lift"
                }`}
              >
                {formatMoney(bill).replace(".00", "")}
              </button>
            ))}
          </div>
          <label className="sr-only" htmlFor="tendered">
            Otro monto recibido
          </label>
          <input
            id="tendered"
            value={typed}
            onChange={(event) => onTyped(event.target.value.replace(/[^\d.,]/g, ""))}
            inputMode="decimal"
            autoComplete="off"
            placeholder="Otro monto"
            className="mt-1.5 h-12 w-full rounded-lg border border-rule bg-well px-3 font-mono outline-none placeholder:font-sans placeholder:text-ink-soft focus:border-notebook"
          />
          <p className="mt-1 flex items-baseline justify-between empty:hidden" aria-live="polite">
            {change > 0 && (
              <>
                <span className="font-bold text-stamp">Vuelto</span>
                <span className="font-display text-3xl leading-none font-black text-stamp tabular">{formatMoney(change)}</span>
              </>
            )}
            {short && <span className="font-semibold text-danger">Faltan {formatMoney(totalCents - (tendered ?? 0))}</span>}
          </p>
        </div>
      )}

      {wallet && (
        <label className="mt-2 flex min-h-13 items-center gap-3 rounded-lg bg-notebook-wash px-3 py-2 text-sm font-semibold text-notebook">
          <input
            type="checkbox"
            checked={payment.walletConfirmed}
            onChange={(event) => onPayment({ ...payment, walletConfirmed: event.target.checked })}
            className="size-5 shrink-0 accent-[var(--notebook)]"
          />
          Ya vi el pago en el celular del negocio
        </label>
      )}

      <button
        type="button"
        onClick={onCharge}
        disabled={busy || totalCents < 0 || short || invalid}
        className="mt-2 flex h-16 w-full items-center justify-between gap-3 rounded-xl bg-sign px-5 font-display text-3xl font-black tracking-wide text-on-sign uppercase transition-colors hover:bg-sign-pressed active:bg-sign-pressed disabled:bg-well disabled:text-ink-faint"
      >
        <span className="flex items-center gap-2">
          {busy && <LoaderCircle className="size-6 animate-spin" aria-hidden />}
          {busy ? "Cobrando" : "Cobrar"}
        </span>
        <kbd className="hidden font-mono text-xs font-medium opacity-80 lg:block">F8</kbd>
        <span className="sr-only">
          {formatMoney(totalCents)} con {methodLabel(payment.method)}
        </span>
      </button>
    </div>
  );
}
