"use client";

import { BookUser, LoaderCircle, PackageCheck, X } from "lucide-react";
import { useState, type ReactNode } from "react";
import { billsFor, creditSplit, limitWarning, methodLabel, PAYMENT_METHODS, type CreditChoice, type PaymentChoice } from "@/domain/counter";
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
  /** Present only when the business lends and the role may authorize it. */
  canLend?: boolean;
  credit?: CreditChoice | null;
  onStartCredit?: () => void;
  /** Offered only when everything on the counter can be held. */
  onHold?: () => void;
  onCredit?: (credit: CreditChoice | null) => void;
  /** The receipt choice, shown right above the charge button when the business invoices. */
  receiptSlot?: ReactNode;
  /** Set while the chosen receipt still misses something, so nothing is charged half-done. */
  receiptBlocked?: boolean;
}

/** Everything needed to charge stays in one place, with the usual payment already chosen. */
export function PaymentDock(props: PaymentDockProps) {
  const { payment, typed, busy, onPayment, onTyped, onCharge, canLend, credit, onStartCredit, onCredit, onHold, receiptSlot, receiptBlocked } = props;
  const [othersOpen, setOthersOpen] = useState(false);
  const [paidNowText, setPaidNowText] = useState(credit && credit.paidNowCents > 0 ? (credit.paidNowCents / 100).toFixed(2) : "");
  const split = credit ? creditSplit(props.totalCents, credit.paidNowCents) : null;
  /** With credit, every cash rule applies only to what is paid now. */
  const totalCents = split ? split.paidCents : props.totalCents;
  const paysNow = totalCents > 0;
  const warning = credit && split ? limitWarning(credit, split.creditCents) : null;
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
      {credit && split && (
        <section aria-label="Fiado" className="mb-2 rounded-xl border-2 border-notebook bg-notebook-wash p-3 text-notebook">
          <div className="flex items-start justify-between gap-2">
            <p className="min-w-0">
              <span className="block text-sm font-semibold">Fiado a</span>
              <span className="block font-semibold break-words">{credit.customerName}</span>
              {credit.balanceCents > 0 && <span className="block text-sm">Ya debe {formatMoney(credit.balanceCents)}</span>}
            </p>
            <button type="button" onClick={() => onCredit?.(null)} aria-label="Quitar fiado" className="grid size-11 shrink-0 place-items-center rounded-lg">
              <X className="size-5" aria-hidden />
            </button>
          </div>
          <label className="mt-2 block text-sm font-semibold" htmlFor="paid-now">
            Paga ahora (opcional)
          </label>
          <input
            id="paid-now"
            value={paidNowText}
            onChange={(event) => {
              const text = event.target.value.replace(/[^\d.,]/g, "");
              setPaidNowText(text);
              onCredit?.({ ...credit, paidNowCents: text ? (parseMoney(text) ?? 0) : 0 });
            }}
            inputMode="decimal"
            autoComplete="off"
            placeholder="0.00"
            className="mt-1 h-12 w-full rounded-lg border border-rule bg-shelf-raised px-3 font-mono text-ink outline-none focus:border-notebook"
          />
          <p className="mt-2 flex items-baseline justify-between font-semibold">
            <span>Queda fiado</span>
            <span className="font-display text-3xl leading-none font-semibold tabular">{formatMoney(split.creditCents)}</span>
          </p>
          {warning && <p className="mt-1 text-sm font-semibold text-warn">{warning}</p>}
        </section>
      )}

      {paysNow && (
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
              className={`h-12 min-w-0 rounded-lg border px-1 text-[0.8125rem] font-semibold transition-colors ${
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
            className="h-12 rounded-lg border border-rule bg-shelf-raised text-[0.8125rem] font-semibold text-ink-mid shadow-lift transition-colors hover:border-rule-strong"
          >
            Otro
          </button>
        )}
      </div>
      )}

      {!credit && (canLend || onHold) && (
        <div className="mt-1.5 flex gap-1.5">
          {canLend && (
            <button
              type="button"
              onClick={onStartCredit}
              className="flex h-12 flex-1 items-center justify-center gap-2 rounded-lg border border-dashed border-notebook font-semibold text-notebook"
            >
              <BookUser className="size-5" aria-hidden />
              Fiar
            </button>
          )}
          {onHold && (
            <button
              type="button"
              onClick={onHold}
              className="flex h-12 flex-1 items-center justify-center gap-2 rounded-lg border border-dashed border-paper-ink-soft font-semibold text-paper-ink"
            >
              <PackageCheck className="size-5" aria-hidden />
              Separar
            </button>
          )}
        </div>
      )}

      {cash && paysNow && (
        <div className="mt-2">
          <div className="grid auto-cols-fr grid-flow-col gap-1.5" role="group" aria-label="Con cuánto paga">
            <button
              type="button"
              aria-pressed={!typed && payment.tenderedCents === null}
              onClick={() => setTendered(null)}
              className={`h-12 rounded-lg border text-sm font-semibold transition-colors ${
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
                className={`h-12 rounded-lg border font-display text-2xl leading-none font-semibold whitespace-nowrap transition-colors tabular ${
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
                <span className="font-semibold text-stamp">Vuelto</span>
                <span className="font-display text-3xl leading-none font-semibold text-stamp tabular">{formatMoney(change)}</span>
              </>
            )}
            {short && <span className="font-semibold text-danger">Faltan {formatMoney(totalCents - (tendered ?? 0))}</span>}
          </p>
        </div>
      )}

      {wallet && paysNow && (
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

      {receiptSlot}

      <button
        type="button"
        onClick={onCharge}
        disabled={busy || totalCents < 0 || short || invalid || receiptBlocked}
        className="mt-2 flex h-16 w-full items-center justify-between gap-3 rounded-xl bg-sign px-5 font-display text-lg font-semibold text-on-sign transition-colors hover:bg-sign-pressed active:bg-sign-pressed disabled:bg-well disabled:text-ink-faint"
      >
        <span className="flex items-center gap-2">
          {busy && <LoaderCircle className="size-6 animate-spin" aria-hidden />}
          {busy ? "Cobrando" : paysNow ? "Cobrar" : "Fiar"}
        </span>
        <kbd className="hidden font-mono text-xs font-medium opacity-80 lg:block">F8</kbd>
        <span className="sr-only">
          {paysNow ? `${formatMoney(totalCents)} con ${methodLabel(payment.method)}` : ""}
          {split && split.creditCents > 0 ? ` y ${formatMoney(split.creditCents)} fiado` : ""}
        </span>
      </button>
    </div>
  );
}
