"use client";

import { Download, TrendingDown, TrendingUp } from "lucide-react";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { ColumnChart, Delta, RankList, Sparkline, TrendChart, type Point } from "@/components/charts/charts";
import { useCountUp } from "@/components/charts/count-up";
import { sentence } from "@/domain/charts";
import { FormProblem } from "@/components/inventory/controls";
import { BranchPicker, Loading, MoneyMix, Page, PageHeader, PeriodPicker, Section, Toolbar, Unavailable } from "@/components/ui/page";
import { periodRange, previousPeriod, type CommissionPeriod } from "@/domain/commissions";
import { formatDate, formatStock, todayInPeru, type StockUnit } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import { busiestHours, changeText, hourLabel, hourWindow, lossComparison, lossReasonLabel, previousName } from "@/domain/reports";
import {
  api,
  errorMessage,
  type PaymentMethod,
  type ReportIdleProduct,
  type ReportLosses,
  type ReportPerson,
  type ReportProduct,
  type ReportSummary,
  type ReportTimeline,
  type ReportWaiter,
} from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { useBranchPlace } from "@/state/branch-place";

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
  /** The period before, slot by slot, to draw as a ghost. */
  before: { timeline: ReportTimeline; products: ReportProduct[] } | null;
}

function Reports({ businessId }: { businessId: string }) {
  const { place, branchId, setBranchId, can, failure: placeFailure } = useBranchPlace(businessId);
  const [period, setPeriod] = useState<CommissionPeriod>("WEEK");
  const [anchor, setAnchor] = useState(todayInPeru);
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const [idle, setIdle] = useState<{ key: string; list: ReportIdleProduct[] } | null>(null);
  const [losses, setLosses] = useState<{ key: string; value: ReportLosses } | null>(null);
  const [waiters, setWaiters] = useState<{ key: string; list: ReportWaiter[] } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);

  const range = periodRange(period, anchor);
  const prior = periodRange(period, previousPeriod(range.from));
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
      // The comparison is a bonus: if it fails, the report still shows.
      Promise.all([
        api.report<ReportTimeline>(businessId, branchId, "timeline", prior.from, prior.to),
        api.report<ReportProduct[]>(businessId, branchId, "top-products", prior.from, prior.to),
      ]).then(
        ([timeline, products]) => ({ timeline, products }),
        () => null,
      ),
    ]).then(
      ([summary, timeline, products, people, before]) => {
        if (active) {
          setLoaded({ key, summary, timeline, products, people, before });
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
  }, [businessId, branchId, allowed, range.from, range.to, prior.from, prior.to, key]);

  // Only a business with tables has waiters; for any other the list comes back empty and nothing shows.
  useEffect(() => {
    if (!branchId || !allowed) return;
    let active = true;
    api.waiterReport(businessId, branchId, range.from, range.to).then(
      (list) => active && setWaiters({ key, list }),
      () => active && setWaiters({ key, list: [] }),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, allowed, range.from, range.to, key]);

  const seesLosses = allowed && can("COST_VIEW");
  useEffect(() => {
    if (!branchId || !seesLosses) return;
    let active = true;
    const lossKey = `${branchId}|${range.from}|${range.to}`;
    api.losses(businessId, branchId, range.from, range.to).then(
      (value) => active && setLosses({ key: lossKey, value }),
      () => active && setLosses(null),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, seesLosses, range.from, range.to]);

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

  if ((failure || placeFailure) && !loaded) return <main className="mx-auto max-w-3xl px-4 py-8"><FormProblem message={failure ?? placeFailure} /></main>;
  if (!place)
    return (
      <Page>
        <Loading />
      </Page>
    );
  if (!allowed) {
    return (
      <Unavailable title="Sin acceso a reportes" detail="Tu rol no puede ver reportes. Pídeselo al dueño del negocio." />
    );
  }
  const today = todayInPeru();
  const isCurrent = range.from <= today && today <= range.to;
  const shown = loaded?.key === key ? loaded : null;
  const exports = can("DATA_EXPORT") && branchId;

  return (
    <Page>
      <PageHeader area="Análisis" title="Reportes" lead={`Cómo le fue al negocio ${range.label === "Hoy" && !isCurrent ? `el ${formatDate(range.from)}` : periodPhrase(period, isCurrent)}.`}>
        <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />
      </PageHeader>

      <Toolbar className="flex flex-wrap items-center gap-2">
        <PeriodPicker period={period} anchor={anchor} today={today} onPeriod={setPeriod} onAnchor={setAnchor} />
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
      </Toolbar>

      {!shown ? (
        <Loading />
      ) : (
        <div className="mt-8 space-y-12">
          {shown.summary.onlyMine && <p className="text-sm text-ink-soft">Ves solo tus propias ventas.</p>}
          <Headline summary={shown.summary} period={period} days={shown.timeline.days.map((item) => item.totalCents)} />
          <WholesaleLine summary={shown.summary} />
          <section aria-label="Cuándo se vende" className="grid gap-12 lg:grid-cols-[minmax(0,1.6fr)_minmax(0,1fr)]">
            {period !== "DAY" ? (
              <Days timeline={shown.timeline} before={shown.before?.timeline ?? null} compareLabel={capital(previousName(period))} />
            ) : (
              <Hours timeline={shown.timeline} before={shown.before?.timeline ?? null} compareLabel={capital(previousName(period))} />
            )}
            <div className="space-y-10">
              <Methods summary={shown.summary} />
              {period !== "DAY" && <Hours timeline={shown.timeline} compact />}
            </div>
          </section>
          <div className="grid gap-12 lg:grid-cols-2">
            <TopProducts products={shown.products} before={shown.before?.products ?? null} total={shown.summary.totalCents} download={exports ? api.reportFileUrl(businessId, branchId, "top-products", range.from, range.to) : null} />
            {!shown.summary.onlyMine && shown.people.length > 1 ? <People people={shown.people} /> : null}
            {waiters?.key === key && waiters.list.length > 0 ? <Waiters waiters={waiters.list} /> : null}
            {!shown.summary.onlyMine && idle?.key === branchId && <Idle products={idle.list} />}
            {!shown.summary.onlyMine && losses?.key === `${branchId}|${range.from}|${range.to}` && (
              <Losses losses={losses.value} periodName={previousName(period)} />
            )}
          </div>
        </div>
      )}
    </Page>
  );
}

function capital(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1);
}

function periodPhrase(period: CommissionPeriod, current: boolean): string {
  if (current) return { DAY: "hoy", WEEK: "esta semana", FORTNIGHT: "esta quincena", MONTH: "este mes" }[period];
  return { DAY: "ese día", WEEK: "esa semana", FORTNIGHT: "esa quincena", MONTH: "ese mes" }[period];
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
          <p className="font-display text-[2.75rem] leading-none font-semibold tabular sm:text-[3.25rem]">
            <CountUp cents={summary.totalCents} />
          </p>
          {period !== "DAY" && <Sparkline values={days} label="Forma de las ventas en el período" />}
        </div>
        <div className="mt-3">
          <Change current={summary.totalCents} previous={summary.previous.totalCents} period={period} />
        </div>
      </div>
      {summary.grossProfitCents != null ? (
        <div className="col-span-2 bg-counter p-5">
          <p className="text-sm text-ink-soft">Ganancia estimada</p>
          <p className="mt-2 font-display text-[2.75rem] leading-none font-semibold tabular sm:text-[3.25rem]">
            <CountUp cents={summary.grossProfitCents} />
          </p>
          {summary.previous.grossProfitCents != null && (
            <div className="mt-3">
              <Change current={summary.grossProfitCents} previous={summary.previous.grossProfitCents} period={period} />
            </div>
          )}
        </div>
      ) : (
        <div className="hidden bg-counter lg:col-span-2 lg:block" />
      )}
      <Figure label="Ventas" value={String(summary.count)} current={summary.count} previous={summary.previous.count} />
      <Figure
        label="Ticket promedio"
        value={formatMoney(summary.averageCents)}
        current={summary.averageCents}
        previous={summary.previous.count > 0 ? Math.round(summary.previous.totalCents / summary.previous.count) : null}
      />
      <Figure label="Devoluciones" value={summary.returnsCents > 0 ? `− ${formatMoney(summary.returnsCents)}` : formatMoney(0)} tone={summary.returnsCents > 0 ? "text-danger" : ""} />
      <Figure label="Neto" value={formatMoney(summary.netCents)} />
    </section>
  );
}

/** What wholesale prices brought in and what they left on the table; only once something sold below its normal price. */
function WholesaleLine({ summary }: { summary: ReportSummary }) {
  if (summary.wholesaleCents <= 0) return null;
  return (
    <p className="-mt-9 text-[15px] text-ink-mid">
      A precio por mayor vendiste <span className="font-mono font-semibold text-ink tabular">{formatMoney(summary.wholesaleCents)}</span>; frente al precio normal,
      dejaste de cobrar <span className="font-mono font-semibold text-ink tabular">{formatMoney(summary.wholesaleGivenUpCents)}</span>.
    </p>
  );
}

function Figure({ label, value, tone = "", current, previous }: { label: string; value: string; tone?: string; current?: number; previous?: number | null }) {
  return (
    <div className="bg-counter px-5 py-4">
      <p className="text-[13px] text-ink-soft">{label}</p>
      <p className="mt-1 flex flex-wrap items-center gap-2">
        <span className={`font-mono text-xl font-semibold tabular ${tone}`}>{value}</span>
        {current != null && <Delta current={current} previous={previous} />}
      </p>
    </div>
  );
}

/** The headline counts up once when the numbers arrive, then stays still. */
function CountUp({ cents }: { cents: number }) {
  const shown = useCountUp(cents);
  return (
    <>
      <span aria-hidden>{formatMoney(shown)}</span>
      <span className="sr-only">{formatMoney(cents)}</span>
    </>
  );
}

function Methods({ summary }: { summary: ReportSummary }) {
  if (summary.byMethod.length === 0) return null;
  return (
    <Section title="Por medio de pago" note="Cuánto entró en efectivo y cuánto al celular o al banco.">
      <MoneyMix totals={summary.byMethod.map((item) => ({ method: item.method as PaymentMethod, amountCents: item.amountCents }))} />
    </Section>
  );
}

function Days({ timeline, before, compareLabel }: { timeline: ReportTimeline; before: ReportTimeline | null; compareLabel: string }) {
  const points: Point[] = timeline.days.map((item, index) => ({
    key: item.day,
    tick: weekday.format(new Date(`${item.day}T12:00:00Z`)).replace(".", ""),
    label: longDay.format(new Date(`${item.day}T12:00:00Z`)),
    value: item.totalCents,
    previous: before ? (before.days[index]?.totalCents ?? 0) : undefined,
  }));
  const best = timeline.days.reduce((top, item) => (item.totalCents > (top?.totalCents ?? 0) ? item : top), timeline.days[0]);
  return (
    <Section title="Por día" note={best && best.totalCents > 0 ? `El mejor día fue el ${longDay.format(new Date(`${best.day}T12:00:00Z`))}.` : "Aún no hay ventas en este período."}>
      {points.length <= 16 ? <ColumnChart title="Ventas por día" compareLabel={compareLabel} points={points.map((point) => ({ ...point, highlight: best?.day === point.key && point.value > 0 }))} height={240} /> : <TrendChart title="Ventas por día" compareLabel={compareLabel} points={points} />}
    </Section>
  );
}

function Hours({ timeline, compact = false, before = null, compareLabel }: { timeline: ReportTimeline; compact?: boolean; before?: ReportTimeline | null; compareLabel?: string }) {
  const peak = busiestHours(timeline.hours);
  const points: Point[] = hourWindow(timeline.hours).map((item) => ({
    key: String(item.hour),
    tick: String(item.hour),
    label: `de ${hourLabel(item.hour)} a ${hourLabel((item.hour + 1) % 24)}`,
    value: item.totalCents,
    previous: before ? (before.hours.find((other) => other.hour === item.hour)?.totalCents ?? 0) : undefined,
    highlight: peak.includes(item.hour),
  }));
  return (
    <Section title="Por hora" note={peak.length > 0 ? sentence(`Se vende más a las ${peak.map(hourLabel).join(", ")}`) : undefined}>
      <ColumnChart title={compact ? "Ventas por hora del período" : "Ventas por hora"} points={points} compareLabel={compareLabel} />
    </Section>
  );
}

function TopProducts({ products, before, total, download }: { products: ReportProduct[]; before: ReportProduct[] | null; total: number; download: string | null }) {
  const top = products.slice(0, 10);
  return (
    <Section
      title="Lo más vendido"
      note={before ? "Los diez productos que más dinero trajeron, su parte del total y cómo cambiaron." : "Los diez productos que más dinero trajeron y su parte del total."}
      action={
        download &&
        products.length > 0 && (
          <a href={download} download className="inline-flex h-8 items-center gap-1.5 rounded-md px-2 text-[13px] font-medium text-ink-soft hover:bg-well hover:text-ink">
            <Download className="size-3.5" aria-hidden />
            Excel
          </a>
        )
      }
    >
      {top.length === 0 ? (
        <p className="py-4 text-ink-soft">Sin ventas en este período.</p>
      ) : (
        <RankList
          title="Lo más vendido"
          detail
          total={total}
          rows={top.map((item) => ({
            key: item.productId,
            tick: item.name,
            label: item.name,
            value: item.amountCents,
            // The list before has a cap: a product missing from it is only "new" when that list was not full.
            previous: before ? (before.find((other) => other.productId === item.productId)?.amountCents ?? (before.length < 50 ? 0 : undefined)) : undefined,
            detail: `${formatStock(item.quantity, item.unit as StockUnit)}${item.profitCents != null ? ` · deja ${formatMoney(item.profitCents)}` : ""}`,
          }))}
        />
      )}
    </Section>
  );
}

function People({ people }: { people: ReportPerson[] }) {
  return (
    <Section title="Por persona" note="Quién vendió cuánto en el período.">
      <RankList
        title="Por persona"
        detail
        rows={people.map((person) => ({ key: person.personId, tick: person.name, label: person.name, value: person.totalCents, detail: person.count === 1 ? "1 venta" : `${person.count} ventas` }))}
      />
    </Section>
  );
}

function Waiters({ waiters }: { waiters: ReportWaiter[] }) {
  return (
    <Section title="Por mozo" note="Lo que cada mozo atendió y se cobró en el período.">
      <RankList
        title="Por mozo"
        detail
        rows={waiters.map((waiter) => ({
          key: waiter.personId,
          tick: waiter.name ?? "Sin nombre",
          label: waiter.name ?? "Sin nombre",
          value: waiter.totalCents,
          detail: `${waiter.orders === 1 ? "1 cuenta" : `${waiter.orders} cuentas`} · ${waiter.dishes === 1 ? "1 plato" : `${waiter.dishes} platos`}`,
        }))}
      />
    </Section>
  );
}

function Losses({ losses, periodName }: { losses: ReportLosses; periodName: string }) {
  return (
    <Section
      title="Lo que se perdió"
      note={`Mercadería que salió sin venderse, a lo que te costó. ${lossComparison(losses.valueCents, losses.previousValueCents, periodName, formatMoney)}`}
      action={<span className="font-mono text-sm font-semibold tabular">{formatMoney(losses.valueCents)}</span>}
    >
      {losses.reasons.length === 0 ? (
        <p className="py-4 text-ink-soft">No se registraron pérdidas en este período.</p>
      ) : (
        <div className="space-y-6">
          <div>
            <h3 className="mb-2 text-[13px] font-medium text-ink-soft">Por motivo</h3>
            <RankList
            title="Por motivo"
            detail
            rows={losses.reasons.map((item) => ({
              key: item.reason,
              tick: lossReasonLabel(item.reason),
              label: lossReasonLabel(item.reason),
              value: item.valueCents,
              detail: item.times === 1 ? "1 vez" : `${item.times} veces`,
            }))}
          />
          </div>
          <div>
            <h3 className="mb-2 text-[13px] font-medium text-ink-soft">Por producto</h3>
            <RankList
            title="Por producto"
            detail
            rows={losses.products.slice(0, 8).map((item) => ({
              key: item.productId,
              tick: item.name,
              label: item.name,
              value: item.valueCents,
              detail: formatStock(item.quantity, item.unit as StockUnit),
            }))}
          />
          </div>
          {losses.people.length > 1 && (
            <div>
              <h3 className="mb-2 text-[13px] font-medium text-ink-soft">Quién lo registró</h3>
              <RankList
              title="Quién lo registró"
              detail
              rows={losses.people.map((item) => ({
                key: item.personId,
                tick: item.name ?? "Sin nombre",
                label: item.name ?? "Sin nombre",
                value: item.valueCents,
                detail: item.times === 1 ? "1 vez" : `${item.times} veces`,
              }))}
            />
            </div>
          )}
        </div>
      )}
    </Section>
  );
}

function Idle({ products }: { products: ReportIdleProduct[] }) {
  const parked = products.reduce((sum, item) => sum + (item.valueCents ?? 0), 0);
  return (
    <Section title="Lo que no se mueve" note={`Con stock y sin ventas en 30 días.${parked > 0 ? ` Tienes ${formatMoney(parked)} parados.` : ""}`}>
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
    </Section>
  );
}
