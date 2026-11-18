"use client";

import { Banknote, BookOpen, ChevronDown, Smartphone } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import { useMemo, useState, type ReactNode } from "react";
import { customerFullName, formatMoney, heroAmountClass, type Customer, type Payment } from "@/domain/sale";
import { Sheet } from "./sheet";

interface CheckoutSheetProps {
  open: boolean;
  totalCents: number;
  customers: Customer[];
  onClose: () => void;
  onPay: (payment: Payment) => void;
}

const BILLS = [1000, 2000, 5000, 10000, 20000];

export function CheckoutSheet({ open, totalCents, customers, onClose, onPay }: CheckoutSheetProps) {
  return (
    <Sheet open={open} title="Cobrar" onClose={onClose}>
      {open && <CheckoutBody totalCents={totalCents} customers={customers} onPay={onPay} />}
    </Sheet>
  );
}

function CheckoutBody({ totalCents, customers, onPay }: Omit<CheckoutSheetProps, "open" | "onClose">) {
  const [expanded, setExpanded] = useState<"cash" | "credit" | null>("cash");
  const [typed, setTyped] = useState("");

  const bills = useMemo(() => BILLS.filter((bill) => bill > totalCents).slice(0, 3), [totalCents]);
  const typedCents = Math.round(Number.parseFloat(typed.replace(",", ".")) * 100);
  const validTyped = Number.isFinite(typedCents) && typedCents >= totalCents;
  const short = typed !== "" && Number.isFinite(typedCents) && typedCents < totalCents;

  const walletClass =
    "flex h-20 flex-col items-start justify-center rounded-xl border border-rule bg-shelf-raised px-4 text-left shadow-lift transition-colors hover:border-rule-strong active:bg-well";

  return (
    <div className="px-5 pt-4 pb-6">
      <p className="font-mono text-xs text-ink-soft">TOTAL A COBRAR</p>
      <p className={`font-display leading-[0.95] font-black whitespace-nowrap tabular ${heroAmountClass(totalCents)}`}>{formatMoney(totalCents)}</p>

      <div className="mt-5 grid grid-cols-2 gap-2">
        <button type="button" onClick={() => onPay({ method: "yape" })} className={walletClass}>
          <span className="flex items-center gap-2 text-xl font-bold">
            <Smartphone className="size-5" aria-hidden />
            Yape
          </span>
          <span className="text-sm text-ink-soft">Ya llegó el pago</span>
        </button>
        <button type="button" onClick={() => onPay({ method: "plin" })} className={walletClass}>
          <span className="flex items-center gap-2 text-xl font-bold">
            <Smartphone className="size-5" aria-hidden />
            Plin
          </span>
          <span className="text-sm text-ink-soft">Ya llegó el pago</span>
        </button>
      </div>

      <div className="mt-3 divide-y divide-rule border-y border-rule">
        <Expandable
          label="Efectivo"
          icon={<Banknote className="size-5" aria-hidden />}
          open={expanded === "cash"}
          onToggle={() => setExpanded(expanded === "cash" ? null : "cash")}
        >
          <div className="grid gap-2">
            <button
              type="button"
              onClick={() => onPay({ method: "cash", tenderedCents: totalCents })}
              className="h-14 rounded-xl bg-ink text-lg font-bold text-counter transition-opacity hover:opacity-90 active:opacity-80"
            >
              Pagó exacto
            </button>
            <div className="grid auto-cols-fr grid-flow-col gap-2">
              {bills.map((bill) => (
                <button
                  key={bill}
                  type="button"
                  onClick={() => onPay({ method: "cash", tenderedCents: bill })}
                  className="h-14 rounded-xl border border-rule bg-shelf-raised font-display text-3xl font-black whitespace-nowrap shadow-lift transition-colors hover:border-rule-strong active:bg-well tabular"
                >
                  {formatMoney(bill).replace(".00", "")}
                </button>
              ))}
            </div>
          </div>
          <form
            className="mt-2 flex gap-2"
            onSubmit={(event) => {
              event.preventDefault();
              if (validTyped) onPay({ method: "cash", tenderedCents: typedCents });
            }}
          >
            <label className="sr-only" htmlFor="tendered">
              Otro monto recibido
            </label>
            <input
              id="tendered"
              value={typed}
              onChange={(event) => setTyped(event.target.value.replace(/[^\d.,]/g, ""))}
              inputMode="decimal"
              autoComplete="off"
              placeholder="Otro monto"
              aria-describedby="tendered-help"
              className="h-14 min-w-0 flex-1 rounded-xl border border-rule bg-well px-4 font-mono text-lg outline-none placeholder:font-sans placeholder:text-ink-soft focus:border-notebook"
            />
            <button
              type="submit"
              disabled={!validTyped}
              className="h-14 rounded-xl bg-ink px-5 font-bold text-counter transition-opacity disabled:opacity-35"
            >
              Cobrar
            </button>
          </form>
          <p id="tendered-help" className="mt-1.5 min-h-5 text-sm font-semibold" aria-live="polite">
            {validTyped && <span className="text-stamp">Vuelto: {formatMoney(typedCents - totalCents)}</span>}
            {short && <span className="text-danger">Faltan {formatMoney(totalCents - typedCents)}</span>}
          </p>
        </Expandable>

        <Expandable
          label="Fiado"
          icon={<BookOpen className="size-5" aria-hidden />}
          open={expanded === "credit"}
          onToggle={() => setExpanded(expanded === "credit" ? null : "credit")}
          tone="notebook"
        >
          <ul className="overflow-hidden rounded-lg bg-[repeating-linear-gradient(transparent,transparent_3.95rem,var(--notebook-wash)_3.95rem,var(--notebook-wash)_4rem)]">
            {customers.map((customer) => {
              const after = customer.balanceCents + totalCents;
              const blocked = after > customer.creditLimitCents;
              return (
                <li key={customer.id}>
                  <button
                    type="button"
                    disabled={blocked}
                    onClick={() => onPay({ method: "credit", customerId: customer.id })}
                    className="flex min-h-16 w-full items-center justify-between gap-3 px-1 py-2 text-left text-notebook transition-colors hover:bg-notebook-wash disabled:cursor-not-allowed disabled:text-ink-soft"
                  >
                    <span className="min-w-0">
                      <span className="block font-semibold">{customerFullName(customer)}</span>
                      <span className="block text-sm">
                        {blocked
                          ? `Supera su límite de ${formatMoney(customer.creditLimitCents)}`
                          : customer.balanceCents > 0
                            ? `Debe ${formatMoney(customer.balanceCents)}`
                            : "Sin deuda"}
                      </span>
                    </span>
                    {!blocked && (
                      <span className="text-right text-sm whitespace-nowrap">
                        <span className="block">Quedaría en</span>
                        <span className="font-mono font-semibold tabular">{formatMoney(after)}</span>
                      </span>
                    )}
                  </button>
                </li>
              );
            })}
          </ul>
        </Expandable>
      </div>
    </div>
  );
}

function Expandable({
  label,
  icon,
  open,
  onToggle,
  tone,
  children,
}: {
  label: string;
  icon: ReactNode;
  open: boolean;
  onToggle: () => void;
  tone?: "notebook";
  children: ReactNode;
}) {
  return (
    <div>
      <button
        type="button"
        aria-expanded={open}
        onClick={onToggle}
        className={`flex h-16 w-full items-center justify-between text-xl font-bold ${tone === "notebook" ? "text-notebook" : ""}`}
      >
        <span className="flex items-center gap-2.5">
          {icon}
          {label}
        </span>
        <ChevronDown className={`size-5 transition-transform duration-150 ${open ? "rotate-180" : ""}`} aria-hidden />
      </button>
      <AnimatePresence initial={false}>
        {open && (
          <motion.div
            initial={{ height: 0, opacity: 0 }}
            animate={{ height: "auto", opacity: 1 }}
            exit={{ height: 0, opacity: 0 }}
            transition={{ duration: 0.16, ease: "easeOut" }}
            className="overflow-hidden"
          >
            <div className="pb-4">{children}</div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
}
