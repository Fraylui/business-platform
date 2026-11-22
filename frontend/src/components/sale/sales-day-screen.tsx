"use client";

import { ReceiptsOfDay } from "./receipts-of-day";
import { MONEY_CHANGES, useLiveChanges } from "@/state/live-changes";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { ReturnPanel } from "@/components/sale/return-panel";
import { Sheet } from "@/components/sheet";
import { methodLabel } from "@/domain/counter";
import { formatStock, todayInPeru, type StockUnit } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import { api, errorMessage, type Branch, type DaySales, type MyAccess, type Permission, type Sale, type SaleShortage } from "@/lib/api";
import { BranchPicker, dayName, DayStepper, Loading, MoneyMix, Page, PageHeader } from "@/components/ui/page";
import { useActiveBusiness } from "@/state/active-business";
import { PrintableTicket, SaleTicket } from "./sale-done";

const timeOf = new Intl.DateTimeFormat("es-PE", { timeStyle: "short", timeZone: "America/Lima" });
const dayOf = new Intl.DateTimeFormat("es-PE", { dateStyle: "medium", timeZone: "America/Lima" });

export function SalesDayScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <SalesDay key={business.id} businessId={business.id} tradeName={business.tradeName} />}
    </div>
  );
}

function SalesDay({ businessId, tradeName }: { businessId: string; tradeName: string }) {
  const [place, setPlace] = useState<{ access: MyAccess; branches: Branch[] } | null>(null);
  const [branchId, setBranchId] = useState<string | null>(null);
  const [day, setDay] = useState(todayInPeru);
  const [result, setResult] = useState<{ key: string; sales: DaySales } | null>(null);
  const [shortages, setShortages] = useState<SaleShortage[]>([]);
  const [failure, setFailure] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  useLiveChanges(businessId, MONEY_CHANGES, (change) => {
    if (!change.branchId || change.branchId === branchId) setRevision((value) => value + 1);
  });
  const [opened, setOpened] = useState<Sale | null>(null);
  const [opening, setOpening] = useState<string | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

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

  const key = `${branchId}|${day}|${revision}`;
  useEffect(() => {
    if (!branchId) return;
    let active = true;
    Promise.all([api.daySales(businessId, branchId, day), api.saleShortages(businessId, branchId).catch(() => [])]).then(
      ([sales, pending]) => {
        if (!active) return;
        setResult({ key, sales });
        setShortages(pending);
        setFailure(null);
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, day, key]);

  const can = (permission: Permission) => Boolean(place && (place.access.owner || permission in place.access.permissions));

  const open = async (saleId: string) => {
    setOpening(saleId);
    setProblem(null);
    try {
      setOpened(await api.sale(businessId, saleId));
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setOpening(null);
    }
  };

  const review = async (shortage: SaleShortage) => {
    setProblem(null);
    try {
      await api.reviewShortage(businessId, shortage.id);
      setRevision((value) => value + 1);
    } catch (reason) {
      setProblem(errorMessage(reason));
    }
  };

  if (failure && !result) {
    return (
      <main className="mx-auto max-w-3xl px-4 py-8">
        <FormProblem message={failure} />
      </main>
    );
  }
  const shown = result?.key === key ? result.sales : null;
  const summary = shown?.summary;

  return (
    <Page>
      <PageHeader area="Operación" title="Ventas" lead={`Lo que se vendió ${dayName(day, todayInPeru())}${shown?.onlyMine ? ", solo tus ventas" : ""}.`}>
        {place && <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />}
        <DayStepper day={day} today={todayInPeru()} onChange={setDay} />
      </PageHeader>

      {!shown ? (
        <Loading />
      ) : (
        <>
          {summary && (
            <section aria-label="Resumen del día" className="mt-8 grid gap-8 border-y border-rule py-7 md:grid-cols-[minmax(0,1fr)_17rem] md:gap-12">
              <div className="min-w-0">
                <p className="text-sm text-ink-soft">Vendido</p>
                <p className="mt-1 flex flex-wrap items-baseline gap-x-4 gap-y-1">
                  <span className="font-display text-[2.75rem] leading-none font-semibold tabular sm:text-[3.25rem]">{formatMoney(summary.totalCents)}</span>
                  <span className="font-mono text-sm text-ink-soft tabular">
                    {summary.count} {summary.count === 1 ? "venta" : "ventas"}
                  </span>
                </p>
                <div className="mt-6 max-w-xl">
                  <MoneyMix totals={summary.byMethod} />
                </div>
              </div>
              <dl className="divide-y divide-rule-soft self-start text-sm md:border-l md:border-rule md:pl-8">
                {summary.grossProfitCents != null && (
                  <Ledger
                    label="Ganancia estimada"
                    value={formatMoney(summary.grossProfitCents)}
                    hint={summary.miscCents > 0 ? `Sin contar ${formatMoney(summary.miscCents)} de productos varios` : undefined}
                    tone="text-stamp"
                  />
                )}
                <Ledger label="Ventas de hasta S/ 5" value={`${formatMoney(summary.smallSalesCents)} · ${summary.smallSalesCount}`} hint="Para la boleta diaria del Nuevo RUS" />
                {summary.returnsCents > 0 && <Ledger label="Devoluciones" value={`− ${formatMoney(summary.returnsCents)}`} hint="Anulaciones y devoluciones" tone="text-danger" />}
              </dl>
            </section>
          )}

          <FormProblem message={problem} />
          {notice && (
            <p role="status" className="mt-4 rounded-lg bg-stamp-wash px-3 py-2 font-medium text-stamp">
              {notice}
            </p>
          )}

          <section aria-label="Lista de ventas" className="mt-6">
            {shown.sales.length === 0 ? (
              <div className="py-16 text-center">
                <p className="font-medium">No hubo ventas {dayName(day, todayInPeru())}.</p>
                <p className="mt-1 text-sm text-ink-soft">Elige otro día con las flechas, o vende desde el mostrador.</p>
              </div>
            ) : (
              <ul>
                {shown.sales.map((sale) => (
                  <li key={sale.id} className="border-b border-rule-soft last:border-b-0">
                    <button
                      type="button"
                      onClick={() => void open(sale.id)}
                      className="grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 gap-y-0.5 py-3 text-left transition-colors hover:bg-shelf sm:-mx-3 sm:grid-cols-[5.5rem_minmax(0,1fr)_9rem_6.5rem] sm:px-3"
                    >
                      <span className="hidden font-mono text-[13px] whitespace-nowrap text-ink-soft tabular sm:col-start-1 sm:row-start-1 sm:block">
                        {timeOf.format(new Date(sale.soldAt))}
                      </span>
                      <span className="col-start-1 row-span-2 row-start-1 min-w-0 sm:col-start-2 sm:row-span-1">
                        <span className={`block truncate font-medium ${sale.voided ? "text-ink-soft line-through" : ""}`}>
                          {sale.firstProductName}
                          {sale.lineCount > 1 && <span className="font-normal text-ink-soft"> y {sale.lineCount - 1} más</span>}
                        </span>
                        <span className="block truncate text-[13px] text-ink-soft">
                          <span className="sm:hidden">{timeOf.format(new Date(sale.soldAt))} · </span>
                          <span className="font-mono">{sale.code}</span>
                          {sale.soldByName ? ` · ${sale.soldByName}` : ""}
                          {sale.offlineRef && <span className="text-notebook"> · sin internet ({sale.offlineRef})</span>}
                          {sale.priceChanged && <span className="font-medium text-warn"> · precio anterior</span>}
                        </span>
                      </span>
                      <span
                        className={`col-start-2 row-start-1 text-right font-mono text-[15px] font-semibold tabular sm:col-start-4 ${sale.voided ? "text-ink-soft line-through" : ""}`}
                      >
                        {formatMoney(sale.totalCents)}
                      </span>
                      <span className="col-start-2 row-start-2 text-right text-[13px] sm:col-start-3 sm:row-start-1 sm:text-left sm:text-sm">
                        <SaleState sale={sale} opening={opening === sale.id} />
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </section>

          {branchId && <ReceiptsOfDay businessId={businessId} branchId={branchId} day={day} revision={revision} />}

          {shortages.length > 0 && (
            <section aria-label="Por regularizar" className="mt-8">
              <h2 className="font-display text-[15px] font-semibold text-ink">Por regularizar</h2>
              <p className="text-sm text-ink-soft">Se vendió más de lo registrado. Revisa el stock real y luego márcalo como revisado.</p>
              <ul className="mt-2 divide-y divide-rule">
                {shortages.map((shortage) => (
                  <li key={shortage.id} className="flex flex-wrap items-center justify-between gap-3 py-2.5">
                    <span className="min-w-0">
                      <span className="block font-semibold">
                        {shortage.productName}
                        {shortage.variantName !== "Única" ? ` · ${shortage.variantName}` : ""}
                      </span>
                      <span className="block text-sm text-ink-soft">
                        Faltaron {formatStock(shortage.quantity, shortage.unit as StockUnit)} · {shortage.saleCode} · {dayOf.format(new Date(shortage.createdAt))}
                      </span>
                    </span>
                    {can("STOCK_ADJUST") && (
                      <button type="button" onClick={() => void review(shortage)} className="h-11 rounded-lg border border-rule-strong px-4 font-semibold">
                        Revisado
                      </button>
                    )}
                  </li>
                ))}
              </ul>
            </section>
          )}
        </>
      )}

      <Sheet open={opened !== null} title={opened ? `Venta ${opened.code}` : "Venta"} onClose={() => setOpened(null)}>
        {opened && (
          <div className="space-y-4 bg-counter p-4">
            <SaleTicket sale={opened} tradeName={tradeName} />
            <ReturnPanel
              key={opened.id}
              businessId={businessId}
              sale={opened}
              today={todayInPeru()}
              canUndo={can("SALES_VOID")}
              onDone={async (message) => {
                setNotice(message);
                setRevision((value) => value + 1);
                try {
                  setOpened(await api.sale(businessId, opened.id));
                } catch (reason) {
                  setProblem(errorMessage(reason));
                }
              }}
            />
          </div>
        )}
      </Sheet>
      {opened && <PrintableTicket sale={opened} tradeName={tradeName} />}
    </Page>
  );
}

function Ledger({ label, value, hint, tone = "" }: { label: string; value: string; hint?: string; tone?: string }) {
  return (
    <div className="py-3 first:pt-0 last:pb-0">
      <dt className="text-ink-soft">{label}</dt>
      <dd className={`mt-0.5 font-mono text-lg font-semibold tabular ${tone}`}>{value}</dd>
      {hint && <dd className="text-xs text-ink-faint">{hint}</dd>}
    </div>
  );
}

/** How the sale was paid, and whatever still needs attention about it. */
function SaleState({ sale, opening }: { sale: DaySales["sales"][number]; opening: boolean }) {
  if (opening) return <span className="text-ink-soft">Abriendo…</span>;
  if (sale.voided)
    return (
      <span className="text-ink-soft">
        {methodLabel(sale.method)}
        <span className="font-medium text-danger"> · anulada</span>
      </span>
    );
  return (
    <span className={sale.walletConfirmed ? "text-ink-soft" : "font-medium text-warn"}>
      {methodLabel(sale.method)}
      {!sale.walletConfirmed && " · por confirmar"}
      {sale.returnedCents > 0 && <span className="font-medium text-warn"> · devolución {formatMoney(sale.returnedCents)}</span>}
    </span>
  );
}
