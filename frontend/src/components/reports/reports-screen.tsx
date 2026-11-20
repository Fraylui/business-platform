"use client";

import { ChevronLeft, ChevronRight, Download, LoaderCircle, TrendingDown, TrendingUp } from "lucide-react";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { periodRange, previousPeriod, type CommissionPeriod } from "@/domain/commissions";
import { methodLabel } from "@/domain/counter";
import { formatDate, formatStock, todayInPeru, type StockUnit } from "@/domain/inventory";
import { addDays } from "@/domain/layaways";
import { formatMoney } from "@/domain/money";
import { barShares, busiestHours, changeText, hourLabel, hourWindow, previousName } from "@/domain/reports";
import {
  api,
  errorMessage,
  type Branch,
  type MyAccess,
  type PaymentMethod,
  type Permission,
  type ReportIdleProduct,
  type ReportPerson,
  type ReportProduct,
  type ReportSummary,
  type ReportTimeline,
} from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";

const PERIODS: { value: CommissionPeriod; label: string }[] = [
  { value: "DAY", label: "Día" },
  { value: "WEEK", label: "Semana" },
  { value: "FORTNIGHT", label: "Quincena" },
  { value: "MONTH", label: "Mes" },
];
const weekday = new Intl.DateTimeFormat("es-PE", { weekday: "short", day: "numeric", timeZone: "UTC" });

export function ReportsScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Reports key={business.id} businessId={business.id} />}
    </div>
  );
}

interface Loaded {
  key: string;
  summary: ReportSummary;
  timeline: ReportTimeline;
  products: ReportProduct[];
  people: ReportPerson[];
}

function Reports({ businessId }: { businessId: string }) {
  const [place, setPlace] = useState<{ access: MyAccess; branches: Branch[] } | null>(null);
  const [branchId, setBranchId] = useState<string | null>(null);
  const [period, setPeriod] = useState<CommissionPeriod>("WEEK");
  const [anchor, setAnchor] = useState(todayInPeru);
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const [idle, setIdle] = useState<{ key: string; list: ReportIdleProduct[] } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId)]).then(
      ([access, branches]) => {
        if (!active) return;
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        setPlace({ access, branches: allowed });
        setBranchId((allowed.find((branch) => branch.main) ?? allowed[0])?.id ?? null);
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const can = (permission: Permission) => Boolean(place && (place.access.owner || permission in place.access.permissions));
  const range = periodRange(period, anchor);
  const key = `${branchId}|${range.from}|${range.to}`;
  const allowed = can("REPORT_VIEW");

  useEffect(() => {
    if (!branchId || !allowed) return;
    let active = true;
    Promise.all([
      api.report<ReportSummary>(businessId, branchId, "summary", range.from, range.to),
      api.report<ReportTimeline>(businessId, branchId, "timeline", range.from, range.to),
      api.report<ReportProduct[]>(businessId, branchId, "top-products", range.from, range.to),
      api.report<ReportPerson[]>(businessId, branchId, "people", range.from, range.to),
    ]).then(
      ([summary, timeline, products, people]) => {
        if (active) {
          setLoaded({ key, summary, timeline, products, people });
          setFailure(null);
        }
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, allowed, range.from, range.to, key]);

  useEffect(() => {
    if (!branchId || !allowed) return;
    let active = true;
    api.idleProducts(businessId, branchId, 30).then(
      (list) => active && setIdle({ key: branchId, list }),
      () => active && setIdle({ key: branchId, list: [] }),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, allowed]);

  if (failure && !loaded) return <main className="mx-auto max-w-3xl px-4 py-8"><FormProblem message={failure} /></main>;
  if (!place) return <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;
  if (!allowed) {
    return (
      <main className="grid min-h-[60dvh] place-items-center px-4 text-center">
        <div>
          <p className="font-display text-2xl font-semibold tracking-tight">Sin acceso a reportes</p>
          <p className="mx-auto mt-2 max-w-sm text-ink-mid">Tu rol no puede ver reportes. Pídeselo al dueño del negocio.</p>
        </div>
      </main>
    );
  }
  const today = todayInPeru();
  const isCurrent = range.from <= today && today <= range.to;
  const shown = loaded?.key === key ? loaded : null;
  const exports = can("DATA_EXPORT") && branchId;

  return (
    <main className="mx-auto w-full max-w-5xl px-4 py-6 sm:px-10 sm:py-10">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="font-mono text-[11px] tracking-[0.12em] text-ink-faint uppercase">Análisis</p>
          <h1 className="mt-1 font-display text-[1.75rem] leading-tight font-semibold sm:text-[2rem]">Reportes</h1>
        </div>
        {place.branches.length > 1 && (
          <label className="text-sm font-semibold">
            Sucursal
            <select value={branchId ?? ""} onChange={(event) => setBranchId(event.target.value)} className="mt-1 block h-11 rounded-lg border border-rule-strong bg-shelf-raised px-3 font-normal">
              {place.branches.map((branch) => (
                <option key={branch.id} value={branch.id}>
                  {branch.name}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>

      <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-y border-rule py-2">
        <div className="flex items-center gap-1">
          <button type="button" aria-label="Período anterior" onClick={() => setAnchor(previousPeriod(range.from))} className="grid size-11 place-items-center rounded-lg hover:bg-shelf">
            <ChevronLeft className="size-5" aria-hidden />
          </button>
          <span className="min-w-36 text-center font-semibold">{range.label === "Hoy" && !isCurrent ? formatDate(range.from) : range.label}</span>
          <button
            type="button"
            aria-label="Período siguiente"
            disabled={isCurrent}
            onClick={() => setAnchor(addDays(range.to, 1))}
            className="grid size-11 place-items-center rounded-lg hover:bg-shelf disabled:opacity-30"
          >
            <ChevronRight className="size-5" aria-hidden />
          </button>
        </div>
        <div role="group" aria-label="Período" className="flex gap-1">
          {PERIODS.map((option) => (
            <button
              key={option.value}
              type="button"
              aria-pressed={period === option.value}
              onClick={() => {
                setPeriod(option.value);
                setAnchor(today);
              }}
              className={`h-10 rounded-lg px-3 text-sm font-semibold ${period === option.value ? "bg-ink text-counter" : "text-ink-mid hover:bg-shelf"}`}
            >
              {option.label}
            </button>
          ))}
        </div>
      </div>

      {!shown ? (
        <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />
      ) : (
        <div className="mt-5 space-y-8">
          {shown.summary.onlyMine && <p className="text-sm text-ink-soft">Ves solo tus propias ventas.</p>}
          <Headline summary={shown.summary} period={period} />
          <Methods summary={shown.summary} />
          <Timeline timeline={shown.timeline} period={period} />
          <TopProducts products={shown.products} download={exports ? api.reportFileUrl(businessId, branchId, "top-products", range.from, range.to) : null} />
          {!shown.summary.onlyMine && shown.people.length > 1 && <People people={shown.people} />}
          {!shown.summary.onlyMine && idle?.key === branchId && <Idle products={idle.list} />}
          {exports && (
            <a
              href={api.reportFileUrl(businessId, branchId, "sales", range.from, range.to)}
              download
              className="flex h-12 items-center justify-center gap-2 rounded-xl border border-rule-strong font-semibold hover:border-ink"
            >
              <Download className="size-5" aria-hidden />
              Descargar ventas en Excel
            </a>
          )}
        </div>
      )}
    </main>
  );
}

function Change({ current, previous, period }: { current: number; previous: number; period: CommissionPeriod }) {
  const change = changeText(current, previous, previousName(period));
  const Icon = change.tone === "down" ? TrendingDown : TrendingUp;
  return (
    <span className={`inline-flex items-center gap-1 text-sm font-semibold ${change.tone === "up" ? "text-paper-stamp" : change.tone === "down" ? "text-danger" : "text-ink-soft"}`}>
      {change.tone !== "same" && <Icon className="size-4" aria-hidden />}
      {change.text}
    </span>
  );
}

function Headline({ summary, period }: { summary: ReportSummary; period: CommissionPeriod }) {
  return (
    <section aria-label="Resumen" className="grid gap-x-8 gap-y-5 sm:grid-cols-2 lg:grid-cols-4">
      <div className="sm:col-span-2">
        <p className="text-sm text-ink-soft">Vendido</p>
        <p className="font-display text-6xl leading-none font-semibold tabular">{formatMoney(summary.totalCents)}</p>
        <Change current={summary.totalCents} previous={summary.previous.totalCents} period={period} />
      </div>
      {summary.grossProfitCents != null && (
        <div className="sm:col-span-2">
          <p className="text-sm text-ink-soft">Ganancia estimada</p>
          <p className="font-display text-6xl leading-none font-semibold tabular">{formatMoney(summary.grossProfitCents)}</p>
          <Change current={summary.grossProfitCents} previous={summary.previous.grossProfitCents ?? 0} period={period} />
        </div>
      )}
      <Figure label="Ventas" value={String(summary.count)} />
      <Figure label="Ticket promedio" value={formatMoney(summary.averageCents)} />
      <Figure label="Devoluciones" value={summary.returnsCents > 0 ? `− ${formatMoney(summary.returnsCents)}` : formatMoney(0)} />
      <Figure label="Neto" value={formatMoney(summary.netCents)} />
    </section>
  );
}

function Figure({ label, value }: { label: string; value: string }) {
  return (
    <div className="border-t border-rule pt-2">
      <p className="text-sm text-ink-soft">{label}</p>
      <p className="font-display text-3xl leading-none font-semibold tabular">{value}</p>
    </div>
  );
}

function Bar({ share, tone = "bg-ink" }: { share: number; tone?: string }) {
  return (
    <span className="block h-3 w-full overflow-hidden rounded-full bg-well">
      <span className={`block h-full rounded-full ${tone}`} style={{ width: `${share}%` }} />
    </span>
  );
}

function Methods({ summary }: { summary: ReportSummary }) {
  if (summary.byMethod.length === 0) return null;
  const shares = barShares(summary.byMethod.map((item) => item.amountCents));
  return (
    <section aria-label="Por medio de pago">
      <h2 className="font-display text-base font-semibold">Por medio de pago</h2>
      <ul className="mt-2 space-y-2">
        {summary.byMethod.map((item, index) => (
          <li key={item.method} className="grid grid-cols-[7rem_minmax(0,1fr)_auto] items-center gap-3">
            <span className="text-sm">{methodLabel(item.method as PaymentMethod)}</span>
            <Bar share={shares[index]} />
            <span className="font-semibold tabular">{formatMoney(item.amountCents)}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Timeline({ timeline, period }: { timeline: ReportTimeline; period: CommissionPeriod }) {
  const peak = busiestHours(timeline.hours);
  const hours = hourWindow(timeline.hours);
  const hourShares = barShares(hours.map((item) => item.totalCents));
  const dayShares = barShares(timeline.days.map((item) => item.totalCents));
  return (
    <section aria-label="Cuándo se vende" className="space-y-6">
      {period !== "DAY" && (
        <div>
          <h2 className="font-display text-base font-semibold">Por día</h2>
          <div className="mt-2 flex h-36 items-end gap-1" role="list">
            {timeline.days.map((item, index) => (
              <div key={item.day} role="listitem" className="flex h-full min-w-0 flex-1 flex-col items-center" title={`${formatDate(item.day)}: ${formatMoney(item.totalCents)}`}>
                <span className="flex w-full flex-1 items-end justify-center">
                  <span className="block w-full max-w-10 rounded-t bg-ink" style={{ height: `${dayShares[index]}%` }} />
                </span>
                {timeline.days.length <= 16 && <span className="mt-1 h-4 truncate text-[11px] leading-4 text-ink-soft">{weekday.format(new Date(`${item.day}T12:00:00Z`))}</span>}
              </div>
            ))}
          </div>
        </div>
      )}
      <div>
        <h2 className="font-display text-base font-semibold">Por hora</h2>
        {peak.length > 0 && <p className="text-sm text-ink-soft">Se vende más a las {peak.map(hourLabel).join(", ")}</p>}
        <div className="mt-2 flex h-28 items-end gap-1">
          {hours.map((item, index) => (
            <div key={item.hour} className="flex h-full min-w-0 flex-1 flex-col items-center" title={`${hourLabel(item.hour)}: ${formatMoney(item.totalCents)}`}>
              <span className="flex w-full flex-1 items-end justify-center">
                <span className={`block w-full max-w-8 rounded-t ${peak.includes(item.hour) ? "bg-sign" : "bg-ink"}`} style={{ height: `${hourShares[index]}%` }} />
              </span>
              <span className="mt-1 h-4 text-[11px] leading-4 text-ink-soft tabular">{item.hour}</span>
            </div>
          ))}
        </div>
      </div>
    </section>
  );
}

function TopProducts({ products, download }: { products: ReportProduct[]; download: string | null }) {
  const top = products.slice(0, 10);
  const shares = barShares(top.map((item) => item.amountCents));
  return (
    <section aria-label="Lo más vendido">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="font-display text-base font-semibold">Lo más vendido</h2>
        {download && products.length > 0 && (
          <a href={download} download className="inline-flex h-10 items-center gap-1.5 text-sm font-semibold underline underline-offset-4">
            <Download className="size-4" aria-hidden />
            Excel
          </a>
        )}
      </div>
      {top.length === 0 ? (
        <p className="py-4 text-ink-mid">Sin ventas en este período.</p>
      ) : (
        <ol className="mt-2 space-y-3">
          {top.map((item, index) => (
            <li key={item.productId}>
              <div className="flex items-baseline justify-between gap-3">
                <span className="min-w-0 truncate font-semibold">
                  {index + 1}. {item.name}
                </span>
                <span className="shrink-0 font-semibold tabular">{formatMoney(item.amountCents)}</span>
              </div>
              <Bar share={shares[index]} tone={index === 0 ? "bg-sign" : "bg-ink"} />
              <p className="mt-0.5 text-sm text-ink-soft">
                {formatStock(item.quantity, item.unit as StockUnit)}
                {item.profitCents != null ? ` · deja ${formatMoney(item.profitCents)}` : ""}
              </p>
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

function People({ people }: { people: ReportPerson[] }) {
  const shares = barShares(people.map((item) => item.totalCents));
  return (
    <section aria-label="Por persona">
      <h2 className="font-display text-base font-semibold">Por persona</h2>
      <ul className="mt-2 space-y-3">
        {people.map((person, index) => (
          <li key={person.personId}>
            <div className="flex items-baseline justify-between gap-3">
              <span className="min-w-0 truncate font-semibold">{person.name}</span>
              <span className="shrink-0 font-semibold tabular">{formatMoney(person.totalCents)}</span>
            </div>
            <Bar share={shares[index]} />
            <p className="mt-0.5 text-sm text-ink-soft">{person.count === 1 ? "1 venta" : `${person.count} ventas`}</p>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Idle({ products }: { products: ReportIdleProduct[] }) {
  const parked = products.reduce((sum, item) => sum + (item.valueCents ?? 0), 0);
  return (
    <section aria-label="Lo que no se mueve">
      <h2 className="font-display text-base font-semibold">Lo que no se mueve</h2>
      <p className="text-sm text-ink-soft">
        Productos con stock que no se vendieron en los últimos 30 días.
        {parked > 0 ? ` Tienes ${formatMoney(parked)} parados en ellos.` : ""}
      </p>
      {products.length === 0 ? (
        <p className="py-4 text-ink-mid">Todo lo que tienes se está vendiendo.</p>
      ) : (
        <ul className="mt-2 divide-y divide-rule">
          {products.slice(0, 15).map((item) => (
            <li key={item.productId} className="flex items-baseline justify-between gap-3 py-2">
              <span className="min-w-0">
                <span className="block truncate font-semibold">{item.name}</span>
                <span className="block text-sm text-ink-soft">
                  Quedan {formatStock(item.stock, item.unit as StockUnit)} · {item.lastSoldAt ? `última venta ${formatDate(item.lastSoldAt.slice(0, 10))}` : "nunca se vendió"}
                </span>
              </span>
              {item.valueCents != null && <span className="shrink-0 font-semibold tabular">{formatMoney(item.valueCents)}</span>}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
