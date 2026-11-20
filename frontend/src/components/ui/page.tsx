"use client";

import { ChevronLeft, ChevronRight } from "lucide-react";
import type { ReactNode } from "react";
import { methodLabel } from "@/domain/counter";
import { addDays } from "@/domain/layaways";
import { formatMoney } from "@/domain/money";
import { mixShares } from "@/domain/money-mix";
import type { PaymentMethod } from "@/lib/api";

/** Where you are and what this screen is for. The small line above says which part of the business it belongs to. */
export function PageHeader({ area, title, lead, children }: { area: string; title: string; lead?: ReactNode; children?: ReactNode }) {
  return (
    <header className="flex flex-wrap items-end justify-between gap-x-6 gap-y-4">
      <div className="min-w-0">
        <p className="font-mono text-[11px] tracking-[0.12em] text-ink-faint uppercase">{area}</p>
        <h1 className="mt-1 font-display text-[1.75rem] leading-tight font-semibold sm:text-[2rem]">{title}</h1>
        {lead && <p className="mt-1 text-ink-soft first-letter:uppercase">{lead}</p>}
      </div>
      {children && <div className="flex flex-wrap items-end gap-2">{children}</div>}
    </header>
  );
}

const longDay = new Intl.DateTimeFormat("es-PE", { weekday: "long", day: "numeric", month: "long", timeZone: "UTC" });

export function dayName(day: string, today: string): string {
  if (day === today) return "hoy";
  if (day === addDays(today, -1)) return "ayer";
  return longDay.format(new Date(`${day}T12:00:00Z`));
}

/** Moves one day at a time, or jumps to any day; never into the future. */
export function DayStepper({ day, today, onChange }: { day: string; today: string; onChange: (day: string) => void }) {
  const step = "grid size-10 place-items-center text-ink-mid transition-colors hover:bg-well hover:text-ink disabled:pointer-events-none disabled:opacity-35";
  return (
    <div className="flex h-10 items-stretch overflow-hidden rounded-lg border border-rule bg-shelf-raised">
      <button type="button" aria-label="Día anterior" onClick={() => onChange(addDays(day, -1))} className={step}>
        <ChevronLeft className="size-4" aria-hidden />
      </button>
      <label className="relative flex items-center border-x border-rule px-3 text-sm font-medium">
        <span className="sr-only">Día</span>
        <input
          type="date"
          value={day}
          max={today}
          onChange={(event) => event.target.value && onChange(event.target.value)}
          className="bg-transparent font-mono text-[13px] tabular outline-none [color-scheme:inherit]"
        />
      </label>
      <button type="button" aria-label="Día siguiente" disabled={day >= today} onClick={() => onChange(addDays(day, 1))} className={step}>
        <ChevronRight className="size-4" aria-hidden />
      </button>
    </div>
  );
}

export function BranchPicker({ branches, value, onChange }: { branches: { id: string; name: string }[]; value: string | null; onChange: (id: string) => void }) {
  if (branches.length < 2) return null;
  return (
    <label className="block">
      <span className="sr-only">Sucursal</span>
      <select
        value={value ?? ""}
        onChange={(event) => onChange(event.target.value)}
        className="h-10 rounded-lg border border-rule bg-shelf-raised px-3 text-sm font-medium"
      >
        {branches.map((branch) => (
          <option key={branch.id} value={branch.id}>
            {branch.name}
          </option>
        ))}
      </select>
    </label>
  );
}

/** Payment methods keep one color each, in the validated series order, so a method looks the same on every screen. */
const METHOD_TONE: Record<PaymentMethod, string> = {
  CASH: "var(--series-1)",
  YAPE: "var(--series-2)",
  PLIN: "var(--series-3)",
  TRANSFER: "var(--series-4)",
  CARD: "var(--series-5)",
};

/** How the money came in: one bar split by payment method, so cash in the drawer and money in the phone read at a glance. */
export function MoneyMix({ totals }: { totals: { method: PaymentMethod; amountCents: number }[] }) {
  const shares = mixShares(totals);
  if (shares.length === 0) return null;
  return (
    <figure aria-label="Cómo entró el dinero">
      <div className="flex h-2 gap-0.5 overflow-hidden rounded-full" aria-hidden>
        {shares.map((share) => (
          <span key={share.method} style={{ flexGrow: share.percent, background: METHOD_TONE[share.method] }} className="min-w-1" />
        ))}
      </div>
      <dl className="mt-3 flex flex-wrap gap-x-5 gap-y-1.5 text-sm">
        {shares.map((share) => (
          <div key={share.method} className="flex items-baseline gap-2">
            <span aria-hidden className="size-2 translate-y-[-1px] self-center rounded-full" style={{ background: METHOD_TONE[share.method] }} />
            <dt className="text-ink-soft">{methodLabel(share.method)}</dt>
            <dd className="font-mono text-[13px] font-medium tabular">{formatMoney(share.amountCents)}</dd>
          </div>
        ))}
      </dl>
    </figure>
  );
}
