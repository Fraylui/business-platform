"use client";

import { ChevronLeft, ChevronRight, Download, LoaderCircle, TrendingDown, TrendingUp } from "lucide-react";
import { useEffect, useState, type ReactNode } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { ColumnChart, RankList, Sparkline, TrendChart, type Point } from "@/components/charts/charts";
import { sentence } from "@/domain/charts";
import { FormProblem } from "@/components/inventory/controls";
import { BranchPicker, MoneyMix, PageHeader } from "@/components/ui/page";
import { periodRange, previousPeriod, type CommissionPeriod } from "@/domain/commissions";
import { formatDate, formatStock, todayInPeru, type StockUnit } from "@/domain/inventory";
import { addDays } from "@/domain/layaways";
import { formatMoney } from "@/domain/money";
import { busiestHours, changeText, hourLabel, hourWindow, previousName } from "@/domain/reports";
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
const longDay = new Intl.DateTimeFormat("es-PE", { weekday: "long", day: "numeric", month: "long", timeZone: "UTC" });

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
    <main className="mx-auto w-full max-w-6xl px-4 py-6 sm:px-10 sm:py-10">
      <PageHeader area="Análisis" title="Reportes" lead={`Cómo le fue al negocio ${range.label === "Hoy" && !isCurrent ? `el ${formatDate(range.from)}` : periodPhrase(period, isCurrent)}.`}>
        <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />
      </PageHeader>

      <div className="sticky top-14 z-20 -mx-4 mt-6 flex flex-wrap items-center gap-2 border-y border-rule bg-counter/90 px-4 py-2.5 backdrop-blur lg:top-0 sm:-mx-10 sm:px-10">
        <div role="group" aria-label="Período" className="flex rounded-lg bg-well p-0.5">
          {PERIODS.map((option) => (
            <button
              key={option.value}
              type="button"
              aria-pressed={period === option.value}
              onClick={() => {
                setPeriod(option.value);
                setAnchor(today);
              }}
              className={`h-8 rounded-md px-3 text-sm transition-colors ${period === option.value ? "bg-shelf-raised font-medium text-ink shadow-lift" : "text-ink-soft hover:text-ink"}`}
            >
              {option.label}
            </button>
          ))}
        </div>
        <div className="flex h-9 items-stretch overflow-hidden rounded-lg border border-rule bg-shelf-raised">
          <button type="button" aria-label="Período anterior" onClick={() => setAnchor(previousPeriod(range.from))} className="grid w-9 place-items-center text-ink-mid hover:bg-well hover:text-ink">
            <ChevronLeft className="size-4" aria-hidden />
          </button>
          <span className="flex min-w-32 items-center justify-center border-x border-rule px-3 font-mono text-[13px] tabular">
            {range.label === "Hoy" && !isCurrent ? formatDate(range.from) : range.label}
          </span>
          <button
            type="button"
            aria-label="Período siguiente"
            disabled={isCurrent}
            onClick={() => setAnchor(addDays(range.to, 1))}
            className="grid w-9 place-items-center text-ink-mid hover:bg-well hover:text-ink disabled:pointer-events-none disabled:opacity-35"
          >
            <ChevronRight className="size-4" aria-hidden />
          </button>
        </div>
        {exports && (
          <a
            href={api.reportFileUrl(businessId, branchId, "sales", range.from, range.to)}
            download
            className="ml-auto inline-flex h-9 items-center gap-2 rounded-lg border border-rule bg-shelf-raised px-3 text-sm font-medium transition-colors hover:border-rule-strong"
          >
            <Download className="size-4" aria-hidden />
            Descargar ventas en Excel
          </a>
        )}
      </div>

      {!shown ? (
        <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />
      ) : (
        <div className="mt-8 space-y-12">
          {shown.summary.onlyMine && <p className="text-sm text-ink-soft">Ves solo tus propias ventas.</p>}
          <Headline summary={shown.summary} period={period} days={shown.timeline.days.map((item) => item.totalCents)} />
          <section aria-label="Cuándo se vende" className="grid gap-12 lg:grid-cols-[minmax(0,1.6fr)_minmax(0,1fr)]">
            {period !== "DAY" ? <Days timeline={shown.timeline} /> : <Hours timeline={shown.timeline} />}
            <div className="space-y-10">
              <Methods summary={shown.summary} />
              {period !== "DAY" && <Hours timeline={shown.timeline} compact />}
            </div>
          </section>
          <div className="grid gap-12 lg:grid-cols-2">
            <TopProducts products={shown.products} download={exports ? api.reportFileUrl(businessId, branchId, "top-products", range.from, range.to) : null} />
            {!shown.summary.onlyMine && shown.people.length > 1 ? <People people={shown.people} /> : null}
            {!shown.summary.onlyMine && idle?.key === branchId && <Idle products={idle.list} />}
          </div>
        </div>
      )}
    </main>
  );
}

function periodPhrase(period: CommissionPeriod, current: boolean): string {
  if (current) return { DAY: "hoy", WEEK: "esta semana", FORTNIGHT: "esta quincena", MONTH: "este mes" }[period];
  return { DAY: "ese día", WEEK: "esa semana", FORTNIGHT: "esa quincena", MONTH: "ese mes" }[period];
}

function SectionTitle({ title, note, children }: { title: string; note?: string; children?: ReactNode }) {
  return (
    <div className="mb-4 flex flex-wrap items-end justify-between gap-2">
      <div>
        <h2 className="font-display text-[15px] font-semibold">{title}</h2>
        {note && <p className="mt-0.5 text-[13px] text-ink-soft">{note}</p>}
      </div>
      {children}
    </div>
  );
}

function Change({ current, previous, period }: { current: number; previous: number; period: CommissionPeriod }) {
  const change = changeText(current, previous, previousName(period));
  const Icon = change.tone === "down" ? TrendingDown : TrendingUp;
  const tone = change.tone === "up" ? "bg-stamp-wash text-stamp" : change.tone === "down" ? "bg-danger/10 text-danger" : "bg-well text-ink-soft";
  return (
    <span className={`inline-flex h-6 items-center gap-1 rounded-full px-2 text-xs font-medium ${tone}`}>
      {change.tone !== "same" && <Icon className="size-3.5" aria-hidden />}
      {change.text}
    </span>
  );
}

function Headline({ summary, period, days }: { summary: ReportSummary; period: CommissionPeriod; days: number[] }) {
  return (
    <section aria-label="Resumen" className="grid grid-cols-2 gap-px overflow-hidden rounded-xl border border-rule bg-rule lg:grid-cols-4">
      <div className="col-span-2 bg-counter p-5">
        <p className="text-sm text-ink-soft">Vendido</p>
        <div className="mt-2 flex flex-wrap items-end justify-between gap-4">
          <p className="font-display text-[2.75rem] leading-none font-semibold sm:text-[3.25rem]">{formatMoney(summary.totalCents)}</p>
          {period !== "DAY" && <Sparkline values={days} label="Forma de las ventas en el período" />}
        </div>
        <div className="mt-3">
          <Change current={summary.totalCents} previous={summary.previous.totalCents} period={period} />
        </div>
      </div>
      {summary.grossProfitCents != null ? (
        <div className="col-span-2 bg-counter p-5">
          <p className="text-sm text-ink-soft">Ganancia estimada</p>
          <p className="mt-2 font-display text-[2.75rem] leading-none font-semibold sm:text-[3.25rem]">{formatMoney(summary.grossProfitCents)}</p>
          <div className="mt-3">
            <Change current={summary.grossProfitCents} previous={summary.previous.grossProfitCents ?? 0} period={period} />
          </div>
        </div>
      ) : (
        <div className="hidden bg-counter lg:col-span-2 lg:block" />
      )}
      <Figure label="Ventas" value={String(summary.count)} />
      <Figure label="Ticket promedio" value={formatMoney(summary.averageCents)} />
      <Figure label="Devoluciones" value={summary.returnsCents > 0 ? `− ${formatMoney(summary.returnsCents)}` : formatMoney(0)} tone={summary.returnsCents > 0 ? "text-danger" : ""} />
      <Figure label="Neto" value={formatMoney(summary.netCents)} />
    </section>
  );
}

function Figure({ label, value, tone = "" }: { label: string; value: string; tone?: string }) {
  return (
    <div className="bg-counter px-5 py-4">
      <p className="text-[13px] text-ink-soft">{label}</p>
      <p className={`mt-1 font-mono text-xl font-semibold tabular ${tone}`}>{value}</p>
    </div>
  );
}

function Methods({ summary }: { summary: ReportSummary }) {
  if (summary.byMethod.length === 0) return null;
  return (
    <section aria-label="Por medio de pago">
      <SectionTitle title="Por medio de pago" note="Cuánto entró en efectivo y cuánto al celular o al banco." />
      <MoneyMix totals={summary.byMethod.map((item) => ({ method: item.method as PaymentMethod, amountCents: item.amountCents }))} />
    </section>
  );
}

function Days({ timeline }: { timeline: ReportTimeline }) {
  const points: Point[] = timeline.days.map((item) => ({
    key: item.day,
    tick: weekday.format(new Date(`${item.day}T12:00:00Z`)).replace(".", ""),
    label: longDay.format(new Date(`${item.day}T12:00:00Z`)),
    value: item.totalCents,
  }));
  const best = timeline.days.reduce((top, item) => (item.totalCents > (top?.totalCents ?? 0) ? item : top), timeline.days[0]);
  return (
    <section aria-label="Por día" className="min-w-0">
      <SectionTitle title="Por día" note={best && best.totalCents > 0 ? `El mejor día fue el ${longDay.format(new Date(`${best.day}T12:00:00Z`))}.` : "Aún no hay ventas en este período."} />
      {points.length <= 16 ? <ColumnChart title="Ventas por día" points={points.map((point) => ({ ...point, highlight: best?.day === point.key && point.value > 0 }))} height={240} /> : <TrendChart title="Ventas por día" points={points} />}
    </section>
  );
}

function Hours({ timeline, compact = false }: { timeline: ReportTimeline; compact?: boolean }) {
  const peak = busiestHours(timeline.hours);
  const points: Point[] = hourWindow(timeline.hours).map((item) => ({
    key: String(item.hour),
    tick: String(item.hour),
    label: `de ${hourLabel(item.hour)} a ${hourLabel((item.hour + 1) % 24)}`,
    value: item.totalCents,
    highlight: peak.includes(item.hour),
  }));
  return (
    <section aria-label="Por hora" className="min-w-0">
      <SectionTitle title="Por hora" note={peak.length > 0 ? sentence(`Se vende más a las ${peak.map(hourLabel).join(", ")}`) : undefined} />
      <ColumnChart title={compact ? "Ventas por hora del período" : "Ventas por hora"} points={points} />
    </section>
  );
}

function TopProducts({ products, download }: { products: ReportProduct[]; download: string | null }) {
  const top = products.slice(0, 10);
  return (
    <section aria-label="Lo más vendido">
      <SectionTitle title="Lo más vendido" note="Los diez productos que más dinero trajeron.">
        {download && products.length > 0 && (
          <a href={download} download className="inline-flex h-8 items-center gap-1.5 rounded-md px-2 text-[13px] font-medium text-ink-soft hover:bg-well hover:text-ink">
            <Download className="size-3.5" aria-hidden />
            Excel
          </a>
        )}
      </SectionTitle>
      {top.length === 0 ? (
        <p className="py-4 text-ink-soft">Sin ventas en este período.</p>
      ) : (
        <RankList
          title="Lo más vendido"
          detail
          rows={top.map((item) => ({
            key: item.productId,
            tick: item.name,
            label: item.name,
            value: item.amountCents,
            detail: `${formatStock(item.quantity, item.unit as StockUnit)}${item.profitCents != null ? ` · deja ${formatMoney(item.profitCents)}` : ""}`,
          }))}
        />
      )}
    </section>
  );
}

function People({ people }: { people: ReportPerson[] }) {
  return (
    <section aria-label="Por persona">
      <SectionTitle title="Por persona" note="Quién vendió cuánto en el período." />
      <RankList
        title="Por persona"
        detail
        rows={people.map((person) => ({ key: person.personId, tick: person.name, label: person.name, value: person.totalCents, detail: person.count === 1 ? "1 venta" : `${person.count} ventas` }))}
      />
    </section>
  );
}

function Idle({ products }: { products: ReportIdleProduct[] }) {
  const parked = products.reduce((sum, item) => sum + (item.valueCents ?? 0), 0);
  return (
    <section aria-label="Lo que no se mueve">
      <SectionTitle title="Lo que no se mueve" note={`Con stock y sin ventas en 30 días.${parked > 0 ? ` Tienes ${formatMoney(parked)} parados.` : ""}`} />
      {products.length === 0 ? (
        <p className="py-4 text-ink-soft">Todo lo que tienes se está vendiendo.</p>
      ) : (
        <ul className="divide-y divide-rule-soft">
          {products.slice(0, 15).map((item) => (
            <li key={item.productId} className="flex items-baseline justify-between gap-3 py-2.5">
              <span className="min-w-0">
                <span className="block truncate text-sm font-medium">{item.name}</span>
                <span className="block text-[13px] text-ink-soft">
                  Quedan {formatStock(item.stock, item.unit as StockUnit)} · {item.lastSoldAt ? `última venta ${formatDate(item.lastSoldAt.slice(0, 10))}` : "nunca se vendió"}
                </span>
              </span>
              {item.valueCents != null && <span className="shrink-0 font-mono text-sm font-semibold tabular">{formatMoney(item.valueCents)}</span>}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
