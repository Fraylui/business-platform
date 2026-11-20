"use client";

import { LoaderCircle } from "lucide-react";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { ReturnPanel } from "@/components/sale/return-panel";
import { Sheet } from "@/components/sheet";
import { salesRows } from "@/domain/cash";
import { methodLabel } from "@/domain/counter";
import { formatStock, todayInPeru, type StockUnit } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import { api, errorMessage, type Branch, type DaySales, type MyAccess, type Permission, type Sale, type SaleShortage } from "@/lib/api";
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
    <main className="mx-auto w-full max-w-3xl px-4 py-5 sm:px-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <h1 className="font-display text-[1.75rem] leading-tight font-semibold tracking-tight sm:text-[2rem]">Ventas</h1>
        <div className="flex flex-wrap gap-2">
          {place && place.branches.length > 1 && (
            <label className="text-sm font-semibold">
              Sucursal
              <select
                value={branchId ?? ""}
                onChange={(event) => setBranchId(event.target.value)}
                className="mt-1 block h-11 rounded-lg border border-rule-strong bg-shelf-raised px-3 font-normal"
              >
                {place.branches.map((branch) => (
                  <option key={branch.id} value={branch.id}>
                    {branch.name}
                  </option>
                ))}
              </select>
            </label>
          )}
          <label className="text-sm font-semibold">
            Día
            <input
              type="date"
              value={day}
              max={todayInPeru()}
              onChange={(event) => event.target.value && setDay(event.target.value)}
              className="mt-1 block h-11 rounded-lg border border-rule-strong bg-shelf-raised px-3 font-normal"
            />
          </label>
        </div>
      </div>

      {!shown ? (
        <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />
      ) : (
        <>
          {shown.onlyMine && <p className="mt-3 text-sm text-ink-soft">Ves solo las ventas que tú hiciste.</p>}
          {summary && (
            <>
          <section aria-label="Resumen del día" className="mt-4 grid grid-cols-2 gap-x-6 gap-y-3 border-y-2 border-ink py-3 sm:grid-cols-4">
            <Figure label="Vendido" value={formatMoney(summary.totalCents)} big />
            <Figure label="Ventas" value={String(summary.count)} big />
            {summary.returnsCents > 0 && <Figure label="Devoluciones" value={`− ${formatMoney(summary.returnsCents)}`} hint="Anulaciones y devoluciones de estas ventas" />}
            <Figure label="Ventas de hasta S/ 5" value={`${formatMoney(summary.smallSalesCents)} · ${summary.smallSalesCount}`} hint="Para la boleta diaria del Nuevo RUS" />
            {summary.grossProfitCents != null && (
              <Figure
                label="Ganancia estimada"
                value={formatMoney(summary.grossProfitCents)}
                hint={summary.miscCents > 0 ? `Sin contar ${formatMoney(summary.miscCents)} de productos varios` : undefined}
              />
            )}
          </section>

          <section aria-label="Por medio de pago" className="mt-3">
            <dl className="flex flex-wrap gap-x-5 gap-y-1 text-sm">
              {salesRows(summary.byMethod)
                .filter((row) => row.amountCents > 0)
                .map((row) => (
                  <div key={row.method} className="flex gap-1.5">
                    <dt className="text-ink-mid">{methodLabel(row.method)}:</dt>
                    <dd className="font-mono font-semibold tabular">{formatMoney(row.amountCents)}</dd>
                  </div>
                ))}
            </dl>
          </section>
            </>
          )}

          <FormProblem message={problem} />
          {notice && (
            <p role="status" className="mt-3 rounded-lg bg-stamp-wash px-3 py-2 font-semibold text-paper-stamp">
              {notice}
            </p>
          )}

          <section aria-label="Lista de ventas" className="mt-5">
            {shown.sales.length === 0 ? (
              <p className="py-10 text-center text-ink-mid">No hay ventas el {dayOf.format(new Date(`${day}T12:00:00-05:00`))}.</p>
            ) : (
              <ul className="divide-y divide-rule">
                {shown.sales.map((sale) => (
                  <li key={sale.id}>
                    <button
                      type="button"
                      onClick={() => void open(sale.id)}
                      className="grid min-h-16 w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 py-2 text-left transition-colors hover:bg-shelf sm:px-2"
                    >
                      <span className="min-w-0">
                        <span className="block truncate font-semibold">
                          {sale.firstProductName}
                          {sale.lineCount > 1 && <span className="font-normal text-ink-soft"> y {sale.lineCount - 1} más</span>}
                        </span>
                        <span className="block text-sm text-ink-soft">
                          {timeOf.format(new Date(sale.soldAt))} · {sale.code}
                          {sale.soldByName ? ` · ${sale.soldByName}` : ""}
                        </span>
                      </span>
                      <span className="text-right">
                        <span className={`block font-display text-2xl leading-none font-semibold tabular ${sale.voided ? "text-ink-soft line-through" : ""}`}>{formatMoney(sale.totalCents)}</span>
                        <span className={`text-sm ${sale.walletConfirmed ? "text-ink-soft" : "font-semibold text-warn"}`}>
                          {opening === sale.id ? "Abriendo" : methodLabel(sale.method)}
                          {!sale.walletConfirmed && " · por confirmar"}
                          {sale.voided ? <span className="font-semibold text-danger"> · anulada</span> : sale.returnedCents > 0 ? <span className="font-semibold text-warn"> · devolución {formatMoney(sale.returnedCents)}</span> : null}
                        </span>
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </section>

          {shortages.length > 0 && (
            <section aria-label="Por regularizar" className="mt-8">
              <h2 className="font-display text-base font-semibold text-ink-mid">Por regularizar</h2>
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
    </main>
  );
}

function Figure({ label, value, hint, big = false }: { label: string; value: string; hint?: string; big?: boolean }) {
  return (
    <div className="min-w-0">
      <p className="text-sm font-semibold text-ink-mid">{label}</p>
      <p className={`font-display leading-none font-semibold tabular ${big ? "text-4xl" : "text-2xl"}`}>{value}</p>
      {hint && <p className="mt-0.5 text-xs text-ink-soft">{hint}</p>}
    </div>
  );
}
