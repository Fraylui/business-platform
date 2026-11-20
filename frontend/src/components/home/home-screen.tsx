"use client";

import { ArrowRight, CircleCheck, LoaderCircle, ShoppingBasket, TrendingDown, TrendingUp } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { RankList, Sparkline } from "@/components/charts/charts";
import { FormProblem } from "@/components/inventory/controls";
import { BranchPicker, MoneyMix, PageHeader } from "@/components/ui/page";
import { greeting, hourInPeru, runningTotals, seesOverview } from "@/domain/home";
import { todayInPeru } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import { changeText } from "@/domain/reports";
import {
  api,
  errorMessage,
  type AlertView,
  type Branch,
  type CashDay,
  type Me,
  type MyAccess,
  type PaymentMethod,
  type ReportProduct,
  type ReportSummary,
  type ReportTimeline,
  type SetupView,
} from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { SetupList } from "./setup-list";

const longToday = new Intl.DateTimeFormat("es-PE", { weekday: "long", day: "numeric", month: "long", timeZone: "America/Lima" });

type Alert = AlertView;

interface Day {
  key: string;
  summary: ReportSummary;
  timeline: ReportTimeline;
  products: ReportProduct[];
  alerts: Alert[];
  cash: CashDay | null;
}

export function HomeScreen({ me }: { me: Me }) {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Overview key={business.id} businessId={business.id} tradeName={business.tradeName} me={me} />}
    </div>
  );
}

function Overview({ businessId, tradeName, me }: { businessId: string; tradeName: string; me: Me }) {
  const router = useRouter();
  const [place, setPlace] = useState<{ access: MyAccess; branches: Branch[] } | null>(null);
  const [branchId, setBranchId] = useState<string | null>(null);
  const [day, setDay] = useState<Day | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [refreshed, setRefreshed] = useState(0);
  const [setup, setSetup] = useState<SetupView | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId)]).then(
      ([access, branches]) => {
        if (!active) return;
        // Whoever only sells has the counter as their start; the overview is for whoever reads the numbers.
        if (!seesOverview(access)) {
          router.replace("/");
          return;
        }
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        setPlace({ access, branches: allowed });
        if (access.owner || "BUSINESS_CONFIGURE" in access.permissions) {
          api.setup(businessId).then(
            (current) => active && setSetup(current),
            () => undefined,
          );
        }
        setBranchId((allowed.find((branch) => branch.main) ?? allowed[0])?.id ?? null);
      },
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, router]);

  // The overview stays current while it is open on the counter: it reloads when the person comes back to it.
  useEffect(() => {
    const onVisible = () => document.visibilityState === "visible" && setRefreshed((count) => count + 1);
    document.addEventListener("visibilitychange", onVisible);
    return () => document.removeEventListener("visibilitychange", onVisible);
  }, []);

  const seesCash = Boolean(place && (place.access.owner || "CASH_VIEW" in place.access.permissions || "CASH_OPERATE" in place.access.permissions));
  const today = todayInPeru();
  const key = `${branchId}|${today}`;

  useEffect(() => {
    if (!branchId) return;
    let active = true;
    Promise.all([
      api.report<ReportSummary>(businessId, branchId, "summary", today, today),
      api.report<ReportTimeline>(businessId, branchId, "timeline", today, today),
      api.report<ReportProduct[]>(businessId, branchId, "top-products", today, today),
      api.alerts(businessId, branchId).then(
        (list) => list.alerts,
        () => [] as Alert[],
      ),
      seesCash ? api.cashDay(businessId, branchId).catch(() => null) : Promise.resolve(null),
    ]).then(
      ([summary, timeline, products, alerts, cash]) => {
        if (!active) return;
        setDay({ key, summary, timeline, products, alerts, cash });
        setFailure(null);
      },
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, today, key, seesCash, refreshed]);

  if (failure && !day) return <main className="mx-auto max-w-3xl px-4 py-8"><FormProblem message={failure} /></main>;
  if (!place) return <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;

  const hour = hourInPeru(new Date());
  const shown = day?.key === key ? day : null;
  const firstName = me.person.firstNames.split(" ")[0];

  return (
    <main className="mx-auto w-full max-w-6xl px-4 py-6 sm:px-10 sm:py-10">
      <PageHeader area="Inicio" title={`${greeting(hour)}, ${firstName}`} lead={`Así va ${tradeName} este ${longToday.format(new Date())}.`}>
        {place.branches.length > 1 && <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />}
        <Link
          href="/"
          className="inline-flex h-10 items-center gap-2 rounded-xl bg-sign px-4 text-sm font-semibold text-on-sign shadow-lift transition-colors hover:bg-sign-pressed"
        >
          <ShoppingBasket className="size-4" aria-hidden />
          Ir a vender
        </Link>
      </PageHeader>

      {setup && <SetupList businessId={businessId} initial={setup} />}

      {!branchId ? (
        <p className="mt-10 text-ink-mid">No tienes una sucursal asignada. Pídele al dueño que te asigne una.</p>
      ) : !shown ? (
        <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />
      ) : (
        // On a phone what needs attention comes right after the day's figure; on a computer it sits beside it.
        <div className="mt-8 grid items-start gap-x-12 gap-y-10 lg:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]">
          <div className="min-w-0 lg:col-start-1 lg:row-start-1">
            <Today summary={shown.summary} timeline={shown.timeline} hour={hour} />
          </div>
          <div className="min-w-0 lg:col-start-2 lg:row-span-2 lg:row-start-1">
            <div className="space-y-10">
              <Attention alerts={shown.alerts} />
              {shown.cash && <Drawer cash={shown.cash} />}
            </div>
          </div>
          <div className="min-w-0 lg:col-start-1 lg:row-start-2">
            <Section title="Lo que más sale hoy" note={shown.products.length > 0 ? "Por lo vendido en soles." : undefined}>
              {shown.products.length > 0 ? (
                <RankList
                  title="Lo que más sale hoy"
                  rows={shown.products.slice(0, 5).map((product) => ({ key: product.productId, label: product.name, tick: product.name, value: product.amountCents }))}
                />
              ) : (
                <Quiet>Cuando cobres la primera venta, aquí verás qué se lleva la gente.</Quiet>
              )}
            </Section>
          </div>
        </div>
      )}
    </main>
  );
}

function Section({ title, note, action, children }: { title: string; note?: string; action?: ReactNode; children: ReactNode }) {
  return (
    <section aria-label={title}>
      <div className="mb-4 flex items-end justify-between gap-3">
        <div>
          <h2 className="font-display text-[15px] font-semibold">{title}</h2>
          {note && <p className="mt-0.5 text-[13px] text-ink-soft">{note}</p>}
        </div>
        {action}
      </div>
      {children}
    </section>
  );
}

function Quiet({ children }: { children: ReactNode }) {
  return <p className="rounded-xl border border-dashed border-rule px-4 py-5 text-sm text-ink-soft">{children}</p>;
}

/** The day in one figure: what came in, against yesterday, with the shape of the hours so far. */
function Today({ summary, timeline, hour }: { summary: ReportSummary; timeline: ReportTimeline; hour: number }) {
  const change = changeText(summary.totalCents, summary.previous.totalCents, "ayer");
  const Icon = change.tone === "down" ? TrendingDown : TrendingUp;
  const tone = change.tone === "up" ? "bg-stamp-wash text-stamp" : change.tone === "down" ? "bg-danger/10 text-danger" : "bg-well text-ink-soft";
  const shape = runningTotals(timeline.hours, hour);
  return (
    <section aria-label="Hoy" className="overflow-hidden rounded-2xl border border-rule bg-shelf-raised shadow-lift">
      <div className="p-5 sm:p-6">
        <p className="text-sm text-ink-soft">Vendido hoy</p>
        <div className="mt-2 flex flex-wrap items-end justify-between gap-4">
          <p className="font-display text-[2.75rem] leading-none font-semibold tabular sm:text-[3.5rem]">{formatMoney(summary.totalCents)}</p>
          {timeline.hours.filter((item) => item.totalCents > 0).length >= 2 && <Sparkline values={shape} label="Cómo se acumularon las ventas de hoy" />}
        </div>
        <p className="mt-3 flex flex-wrap items-center gap-x-3 gap-y-2">
          <span className={`inline-flex h-6 items-center gap-1 rounded-full px-2 text-xs font-medium ${tone}`}>
            {change.tone !== "same" && <Icon className="size-3.5" aria-hidden />}
            {change.text}
          </span>
          {summary.onlyMine && <span className="text-xs text-ink-soft">Solo tus ventas</span>}
        </p>
      </div>
      <dl className="grid grid-cols-3 border-t border-rule-soft">
        <Figure label="Ventas" value={String(summary.count)} />
        <Figure label="Promedio" value={formatMoney(summary.averageCents)} />
        {summary.grossProfitCents != null ? (
          <Figure label="Ganancia" value={formatMoney(summary.grossProfitCents)} />
        ) : (
          <Figure label="Neto" value={formatMoney(summary.netCents)} />
        )}
      </dl>
    </section>
  );
}

function Figure({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-0 border-l border-rule-soft px-3.5 py-4 first:border-l-0 sm:px-6">
      <dt className="truncate text-[13px] text-ink-soft">{label}</dt>
      <dd className="mt-1 font-mono text-[15px] font-semibold whitespace-nowrap tabular sm:text-xl">{value}</dd>
    </div>
  );
}

/** What needs the owner today, each with the place to fix it. Nothing pending is good news, said plainly. */
function Attention({ alerts }: { alerts: Alert[] }) {
  return (
    <Section title="Pide tu atención" note={alerts.length > 0 ? "Toca uno para resolverlo." : undefined}>
      {alerts.length === 0 ? (
        <p className="flex items-center gap-2.5 rounded-xl bg-stamp-wash px-4 py-3.5 text-sm font-medium text-stamp">
          <CircleCheck className="size-4.5 shrink-0" aria-hidden />
          Todo en orden por ahora.
        </p>
      ) : (
        <ul className="divide-y divide-rule-soft overflow-hidden rounded-xl border border-rule bg-shelf-raised">
          {alerts.map((alert) => (
            <li key={alert.kind}>
              <Link href={alert.link} className="group flex items-center gap-3 px-4 py-3 transition-colors hover:bg-shelf">
                <span className="grid h-7 min-w-7 place-items-center rounded-full bg-warn-wash px-1.5 font-mono text-xs font-semibold text-warn tabular">
                  {alert.count}
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-medium">{alert.title}</span>
                  {alert.detail && <span className="block truncate text-[13px] text-ink-soft">{alert.detail}</span>}
                </span>
                <ArrowRight className="size-4 shrink-0 text-ink-faint transition-transform group-hover:translate-x-0.5 group-hover:text-ink" aria-hidden />
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Section>
  );
}

/** The drawer: what should be there now, and how the day's money came in. */
function Drawer({ cash }: { cash: CashDay }) {
  const totals = cash.salesByMethod.map((item) => ({ method: item.method as PaymentMethod, amountCents: item.amountCents }));
  return (
    <Section
      title="En la caja"
      action={
        <Link href="/caja" className="text-sm font-medium text-ink-mid underline-offset-4 hover:text-ink hover:underline">
          Ver caja
        </Link>
      }
    >
      <p className="text-[13px] text-ink-soft">Debe haber en efectivo</p>
      <p className="mt-1 font-display text-3xl font-semibold tabular">{formatMoney(cash.expectedCashCents ?? 0)}</p>
      {totals.length > 0 && (
        <div className="mt-5">
          <p className="mb-2 text-[13px] text-ink-soft">Cobrado hoy, por medio de pago</p>
          <MoneyMix totals={totals} />
        </div>
      )}
    </Section>
  );
}
