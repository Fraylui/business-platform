"use client";

import { ChevronLeft, ChevronRight } from "lucide-react";
import type { ReactNode } from "react";
import { PERIOD_OPTIONS, periodRange, previousPeriod, type CommissionPeriod } from "@/domain/commissions";
import { methodLabel } from "@/domain/counter";
import { formatDate } from "@/domain/inventory";
import { addDays } from "@/domain/layaways";
import { formatMoney } from "@/domain/money";
import { mixShares } from "@/domain/money-mix";
import type { PaymentMethod } from "@/lib/api";

/**
 * The frame of every screen: the same width and the same left edge everywhere, so moving between screens never makes the
 * content jump. A form or a settings page keeps a shorter reading measure, still aligned to the same edge.
 */
export function Page({ measure = "full", children }: { measure?: "full" | "reading"; children: ReactNode }) {
  return (
    <main className="mx-auto w-full max-w-6xl px-4 py-6 sm:px-10 sm:py-10">
      {measure === "reading" ? <div className="max-w-4xl">{children}</div> : children}
    </main>
  );
}

/** The controls that shape a list or a report. It stays in view while scrolling and never reaches past the page edges. */
export function Toolbar({ className = "", children }: { className?: string; children: ReactNode }) {
  return <div className={`sticky top-14 z-20 mt-6 border-y border-rule bg-counter/92 py-2.5 backdrop-blur lg:top-0 ${className}`}>{children}</div>;
}

/** A titled part of a screen: one short title, an optional line that says why it matters, and an optional action. */
export function Section({ title, note, action, children, className = "" }: { title: string; note?: ReactNode; action?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section aria-label={title} className={`min-w-0 ${className}`}>
      <div className="mb-4 flex flex-wrap items-end justify-between gap-3">
        <div className="min-w-0">
          <h2 className="font-display text-[15px] font-semibold">{title}</h2>
          {note && <p className="mt-0.5 text-[13px] text-ink-soft">{note}</p>}
        </div>
        {action}
      </div>
      {children}
    </section>
  );
}

/**
 * A list with nothing in it yet: an empty shelf label, aligned like the list it stands for, that says what to do next.
 * It never shouts with a giant centered title.
 */
export function Empty({ title, detail, children, className = "mt-6" }: { title: string; detail: ReactNode; children?: ReactNode; className?: string }) {
  return (
    <div className={`rounded-xl border border-dashed border-rule-strong px-5 py-5 ${className}`}>
      <p className="font-display text-base font-semibold">{title}</p>
      <p className="mt-1 max-w-prose text-sm text-ink-mid">{detail}</p>
      {children && <div className="mt-4 flex flex-wrap items-center gap-2">{children}</div>}
    </div>
  );
}

/**
 * Waiting, drawn as the shape of what is coming: a figure and rows for a screen, rows for a list, a few lines for a
 * small block. It never leaves a lone spinner in an empty page, and it stays still for whoever asked for less motion.
 */
export function Loading({ shape = "page", label = "Cargando" }: { shape?: "page" | "list" | "block"; label?: string }) {
  const bar = "rounded-md bg-well motion-safe:animate-pulse";
  return (
    <div role="status" aria-label={label} className={shape === "page" ? "mt-10 space-y-8" : shape === "list" ? "mt-6 space-y-3" : "space-y-2.5 py-2"}>
      {shape === "page" && (
        <div className="space-y-3">
          <div className={`${bar} h-4 w-28`} />
          <div className={`${bar} h-12 w-56`} />
        </div>
      )}
      {Array.from({ length: shape === "block" ? 3 : 5 }, (_, index) => (
        <div key={index} className={`${bar} ${shape === "block" ? "h-3.5" : "h-11"}`} style={{ width: `${[100, 92, 96, 88, 94][index]}%` }} />
      ))}
    </div>
  );
}

/** A short confirmation that floats above the bottom of the screen for a moment, read aloud by screen readers. */
export function Notice({ message }: { message: string | null }) {
  if (!message) return null;
  return (
    <p role="status" className="fixed inset-x-4 bottom-5 z-50 mx-auto max-w-sm rounded-xl bg-ink px-4 py-3 text-center font-semibold text-counter shadow-float">
      {message}
    </p>
  );
}

/** A whole screen this person cannot use yet: why, and where it is turned on. */
export function Unavailable({ title, detail }: { title: string; detail: string }) {
  return (
    <Page>
      <div className="max-w-md border-l-2 border-rule-strong py-1 pl-5">
        <p className="font-display text-xl font-semibold">{title}</p>
        <p className="mt-1.5 text-ink-mid">{detail}</p>
      </div>
    </Page>
  );
}

/**
 * Which stretch of time a screen shows: day, week, fortnight or month, and which one, stepping back and forward but never
 * into the future. Reports and commissions read time the same way.
 */
export function PeriodPicker({ period, anchor, today, onPeriod, onAnchor }: { period: CommissionPeriod; anchor: string; today: string; onPeriod: (period: CommissionPeriod) => void; onAnchor: (day: string) => void }) {
  const range = periodRange(period, anchor);
  const isCurrent = range.from <= today && today <= range.to;
  return (
    <div className="flex flex-wrap items-center gap-2">
      <div role="group" aria-label="Período" className="flex rounded-lg bg-well p-0.5">
        {PERIOD_OPTIONS.map((option) => (
          <button
            key={option.value}
            type="button"
            aria-pressed={period === option.value}
            onClick={() => {
              onPeriod(option.value);
              onAnchor(today);
            }}
            className={`h-8 rounded-md px-3 text-sm transition-colors ${period === option.value ? "bg-shelf-raised font-medium text-ink shadow-lift" : "text-ink-soft hover:text-ink"}`}
          >
            {option.label}
          </button>
        ))}
      </div>
      <div className="flex h-9 items-stretch overflow-hidden rounded-lg border border-rule bg-shelf-raised">
        <button type="button" aria-label="Período anterior" onClick={() => onAnchor(previousPeriod(range.from))} className="grid w-9 place-items-center text-ink-mid hover:bg-well hover:text-ink">
          <ChevronLeft className="size-4" aria-hidden />
        </button>
        <span className="flex min-w-32 items-center justify-center border-x border-rule px-3 font-mono text-[13px] tabular">
          {range.label === "Hoy" && !isCurrent ? formatDate(range.from) : range.label}
        </span>
        <button
          type="button"
          aria-label="Período siguiente"
          disabled={isCurrent}
          onClick={() => onAnchor(addDays(range.to, 1))}
          className="grid w-9 place-items-center text-ink-mid hover:bg-well hover:text-ink disabled:pointer-events-none disabled:opacity-35"
        >
          <ChevronRight className="size-4" aria-hidden />
        </button>
      </div>
    </div>
  );
}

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

const shortDay = new Intl.DateTimeFormat("es-PE", { weekday: "short", day: "numeric", month: "short", timeZone: "UTC" });

/** "Hoy", "Ayer" or "vie 14 nov": short enough for a toolbar. */
export function shortDayName(day: string, today: string): string {
  if (day === today) return "Hoy";
  if (day === addDays(today, -1)) return "Ayer";
  return shortDay.format(new Date(`${day}T12:00:00Z`)).replace(/\./g, "");
}

export function dayName(day: string, today: string): string {
  if (day === today) return "hoy";
  if (day === addDays(today, -1)) return "ayer";
  return longDay.format(new Date(`${day}T12:00:00Z`));
}

/** Moves one day at a time, or jumps to any day; never into the future unless `future` lets an agenda look ahead. */
export function DayStepper({ day, today, onChange, future = false }: { day: string; today: string; onChange: (day: string) => void; future?: boolean }) {
  const step = "grid size-10 place-items-center text-ink-mid transition-colors hover:bg-well hover:text-ink disabled:pointer-events-none disabled:opacity-35";
  return (
    <div className="flex h-10 items-stretch overflow-hidden rounded-lg border border-rule bg-shelf-raised">
      <button type="button" aria-label="Día anterior" onClick={() => onChange(addDays(day, -1))} className={step}>
        <ChevronLeft className="size-4" aria-hidden />
      </button>
      <label className="relative flex min-w-32 cursor-pointer items-center justify-center border-x border-rule px-3 text-sm font-medium focus-within:bg-well hover:bg-well">
        <span aria-hidden className="first-letter:uppercase">{shortDayName(day, today)}</span>
        <input
          type="date"
          aria-label="Elegir día"
          value={day}
          max={future ? undefined : today}
          onChange={(event) => event.target.value && onChange(event.target.value)}
          onClick={(event) => event.currentTarget.showPicker?.()}
          className="absolute inset-0 cursor-pointer opacity-0 [color-scheme:inherit]"
        />
      </label>
      <button type="button" aria-label="Día siguiente" disabled={!future && day >= today} onClick={() => onChange(addDays(day, 1))} className={step}>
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
