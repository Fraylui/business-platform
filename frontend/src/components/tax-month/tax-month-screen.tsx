"use client";

import {
  AlertTriangle,
  CalendarClock,
  ChevronLeft,
  ChevronRight,
  Download,
} from "lucide-react";
import Link from "next/link";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import {
  Loading,
  Page,
  PageHeader,
  Section,
  Toolbar,
  Unavailable,
} from "@/components/ui/page";
import { formatDate, todayInPeru } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import {
  REGIME_NAMES,
  dueText,
  periodName,
  rateText,
  shiftPeriod,
} from "@/domain/tax-month";
import { api, ApiError, errorMessage, type TaxMonth } from "@/lib/api";
import { SunatCheck } from "@/components/tax-month/sunat-check";
import { useActiveBusiness } from "@/state/active-business";

export function TaxMonthScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && (
        <MonthWithSunat key={business.id} businessId={business.id} />
      )}
    </div>
  );
}

type State =
  | { key: string; month: TaxMonth }
  | { key: string; problem: { code: string | null; message: string } };

function MonthWithSunat({ businessId }: { businessId: string }) {
  const current = todayInPeru().slice(0, 7);
  // Without a choice, the server opens the next month to declare.
  const [chosen, setChosen] = useState<string | null>(null);
  const [state, setState] = useState<State | null>(null);
  const key = chosen ?? "next";

  useEffect(() => {
    let active = true;
    api.taxMonth(businessId, chosen ?? undefined).then(
      (month) => active && setState({ key, month }),
      (error: unknown) =>
        active &&
        setState({
          key,
          problem: {
            code: error instanceof ApiError ? error.code : null,
            message: errorMessage(error),
          },
        }),
    );
    return () => {
      active = false;
    };
  }, [businessId, chosen, key]);

  const shown = state?.key === key ? state : null;
  const period =
    chosen ?? (state && "month" in state ? state.month.period : null);
  const setPeriod = (next: string) => setChosen(next);
  if (shown && "problem" in shown && shown.problem.code === "FORBIDDEN") {
    return (
      <Unavailable
        title="Solo para el dueño"
        detail="Esta pantalla muestra los impuestos del negocio. La ve el dueño o quien configura el negocio."
      />
    );
  }
  if (shown && "problem" in shown && shown.problem.code === "NO_RUC") {
    return (
      <Page measure="reading">
        <PageHeader area="Análisis" title="Tu mes con SUNAT" />
        <div className="mt-8 max-w-lg border-l-2 border-rule-strong py-1 pl-5">
          <p className="font-display text-lg font-semibold">
            Tu negocio todavía no tiene régimen
          </p>
          <p className="mt-1.5 text-ink-mid">
            Si tienes RUC, elige tu régimen tributario y aquí verás cada mes
            cuánto vendiste, cuánto IGV te tocaría y cuándo vence tu
            declaración.
          </p>
          <Link
            href="/ajustes"
            className="mt-4 inline-flex h-9 items-center rounded-lg border border-rule bg-shelf-raised px-3 text-sm font-medium hover:border-rule-strong"
          >
            Ir a Ajustes
          </Link>
        </div>
      </Page>
    );
  }

  return (
    <Page measure="reading">
      <PageHeader
        area="Análisis"
        title="Tu mes con SUNAT"
        lead="Cuánto vendiste y compraste, lo que te tocaría pagar y cuándo declarar."
      />
      <Toolbar className="flex flex-wrap items-center gap-2">
        {period && (
          <div className="inline-flex items-center rounded-lg border border-rule bg-shelf-raised">
            <button
              type="button"
              aria-label="Mes anterior"
              onClick={() => setPeriod(shiftPeriod(period, -1))}
              className="grid size-9 place-items-center hover:text-ink"
            >
              <ChevronLeft className="size-4" aria-hidden />
            </button>
            <span className="min-w-36 text-center text-sm font-medium first-letter:uppercase">
              {periodName(period)}
            </span>
            <button
              type="button"
              aria-label="Mes siguiente"
              disabled={period >= current}
              onClick={() => setPeriod(shiftPeriod(period, 1))}
              className="grid size-9 place-items-center hover:text-ink disabled:opacity-35"
            >
              <ChevronRight className="size-4" aria-hidden />
            </button>
          </div>
        )}
        <a
          href={api.exportUrl(businessId)}
          download
          className="ml-auto inline-flex h-9 items-center gap-2 rounded-lg border border-rule bg-shelf-raised px-3 text-sm font-medium transition-colors hover:border-rule-strong"
        >
          <Download className="size-4" aria-hidden />
          Descargar todo para tu contador
        </a>
      </Toolbar>

      {!shown ? (
        <Loading />
      ) : "problem" in shown ? (
        <div className="mt-8">
          <FormProblem message={shown.problem.message} />
        </div>
      ) : (
        <>
          <Month month={shown.month} />
          {["RER", "RMT", "GENERAL"].includes(shown.month.regime) && (
            <div className="mt-12">
              <SunatCheck businessId={businessId} />
            </div>
          )}
        </>
      )}
    </Page>
  );
}

function Month({ month }: { month: TaxMonth }) {
  const due = dueText(
    month.period,
    month.dueDate ?? null,
    month.daysLeft ?? null,
  );
  const nuevoRus = month.regime === "NRUS" ? month.nuevoRus : null;
  // A past date stays calm: the owner may well have declared already.
  const dueTone =
    due.tone === "soon"
      ? "border-warn bg-warn-wash"
      : due.tone === "late"
        ? "border-rule text-ink-mid"
        : "border-rule";
  return (
    <div className="mt-8 space-y-10">
      <p
        className={`flex items-start gap-3 rounded-xl border px-4 py-3 ${dueTone}`}
      >
        <CalendarClock className="mt-0.5 size-5 shrink-0" aria-hidden />
        <span>
          <span className="font-medium">{due.text}</span>
          <span className="block text-[13px] text-ink-soft">
            {REGIME_NAMES[month.regime] ?? month.regime} · según el último
            dígito de tu RUC.
          </span>
        </span>
      </p>

      <Section
        title="Lo que te tocaría pagar"
        note="Es un estimado para conversar con tu contador. No reemplaza tu declaración."
      >
        {nuevoRus ? (
          <Figures
            rows={[
              [
                "Cuota del Nuevo RUS",
                nuevoRus.category === "OVER"
                  ? "Te pasaste del tope"
                  : formatMoney(nuevoRus.feeCents),
              ],
              [
                "Categoría",
                nuevoRus.category === "ONE"
                  ? "1 (hasta S/ 5 000 al mes)"
                  : nuevoRus.category === "TWO"
                    ? "2 (hasta S/ 8 000 al mes)"
                    : "Fuera del Nuevo RUS",
              ],
            ]}
          />
        ) : (
          <Figures
            lead={
              month.igvBalanceCents >= 0
                ? formatMoney(month.igvBalanceCents + month.income.cents)
                : formatMoney(month.income.cents)
            }
            rows={[
              month.igvBalanceCents >= 0
                ? ["IGV del mes", formatMoney(month.igvBalanceCents)]
                : [
                    "IGV: saldo a tu favor",
                    formatMoney(-month.igvBalanceCents),
                  ],
              [
                `Pago a cuenta de renta (${rateText(month.income.rateBasisPoints)})`,
                formatMoney(month.income.cents),
              ],
            ]}
            foot={
              month.income.confirmWithAccountant
                ? "En el Régimen General la tasa depende de tu coeficiente: confírmala con tu contador."
                : undefined
            }
          />
        )}
      </Section>

      <div className="grid gap-10 sm:grid-cols-2">
        <Section title="Ventas del mes">
          <Figures
            lead={formatMoney(month.sales.totalCents)}
            rows={[
              ...(nuevoRus
                ? []
                : ([
                    ["Valor sin IGV", formatMoney(month.sales.taxedValueCents)],
                    ["IGV cobrado", formatMoney(month.sales.taxCents)],
                  ] as [string, string][])),
              ...(month.sales.exemptCents
                ? ([["Exonerado", formatMoney(month.sales.exemptCents)]] as [
                    string,
                    string,
                  ][])
                : []),
              ...(month.sales.unaffectedCents
                ? ([["Inafecto", formatMoney(month.sales.unaffectedCents)]] as [
                    string,
                    string,
                  ][])
                : []),
            ]}
          />
        </Section>
        <Section title="Compras del mes">
          <Figures
            lead={formatMoney(month.purchases.totalCents)}
            rows={
              nuevoRus
                ? []
                : [
                    [
                      "IGV de tus facturas de compra",
                      formatMoney(month.purchases.taxCents),
                    ],
                  ]
            }
            foot={
              nuevoRus
                ? undefined
                : "Solo las facturas registradas con su IGV te lo descuentan."
            }
          />
        </Section>
      </div>

      <Warnings month={month} />
    </div>
  );
}

function Warnings({ month }: { month: TaxMonth }) {
  const items: { key: string; text: string }[] = [];
  const nuevoRus = month.regime === "NRUS" ? month.nuevoRus : null;
  if (nuevoRus?.overYearCap)
    items.push({
      key: "year-over",
      text: `En el año ya sumas ${formatMoney(nuevoRus.yearAmountCents)}: pasaste el tope de S/ 96 000 del Nuevo RUS. Habla con tu contador para cambiar de régimen.`,
    });
  else if (nuevoRus?.nearYearCap)
    items.push({
      key: "year-near",
      text: `En el año ya sumas ${formatMoney(nuevoRus.yearAmountCents)}, cerca del tope de S/ 96 000 del Nuevo RUS.`,
    });
  if (nuevoRus?.nearMonthCap)
    items.push({
      key: "month-near",
      text: `Este mes llegaste a ${formatMoney(nuevoRus.monthAmountCents)}, cerca del tope de S/ 8 000 al mes.`,
    });
  for (const purchase of month.cashPurchases) {
    items.push({
      key: purchase.id,
      text: `Compra N.° ${purchase.number} del ${formatDate(purchase.purchasedOn)}${purchase.supplierName ? ` a ${purchase.supplierName}` : ""} por ${formatMoney(purchase.totalCents)}: pagaste ${formatMoney(purchase.cashCents)} en efectivo. Desde S/ 2 000 se paga por banco, o SUNAT no reconoce ese gasto ni su IGV.`,
    });
  }
  return (
    <Section
      title="Para tener en cuenta"
      note={items.length ? undefined : "Nada que revisar este mes."}
    >
      {items.length > 0 && (
        <ul className="space-y-2">
          {items.map((item) => (
            <li
              key={item.key}
              className="flex items-start gap-3 rounded-xl bg-warn-wash px-4 py-3 text-[14px]"
            >
              <AlertTriangle
                className="mt-0.5 size-4 shrink-0 text-warn"
                aria-hidden
              />
              {item.text}
            </li>
          ))}
        </ul>
      )}
    </Section>
  );
}

function Figures({
  lead,
  rows,
  foot,
}: {
  lead?: string;
  rows: [string, string][];
  foot?: string;
}) {
  return (
    <div>
      {lead && (
        <p className="font-display text-[1.75rem] leading-none font-semibold tabular-nums">
          {lead}
        </p>
      )}
      {rows.length > 0 && (
        <dl className={`divide-y divide-rule ${lead ? "mt-4" : ""}`}>
          {rows.map(([label, value]) => (
            <div
              key={label}
              className="flex items-baseline justify-between gap-4 py-2 text-[14px]"
            >
              <dt className="text-ink-mid">{label}</dt>
              <dd className="font-medium tabular-nums">{value}</dd>
            </div>
          ))}
        </dl>
      )}
      {foot && <p className="mt-2 text-[13px] text-ink-soft">{foot}</p>}
    </div>
  );
}
