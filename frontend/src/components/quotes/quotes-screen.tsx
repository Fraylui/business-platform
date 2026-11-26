"use client";

import { Search } from "lucide-react";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { Sheet } from "@/components/sheet";
import { Empty, Loading, Notice, Page, PageHeader, Toolbar, Unavailable } from "@/components/ui/page";
import { FilterChips } from "@/components/ui/table";
import { formatDate } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import { QUOTE_STATUSES, quoteStatusLabel } from "@/domain/quotes";
import { api, errorMessage, type MyAccess, type QuoteDetail, type QuoteStatus, type QuoteSummary } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { QuoteCard } from "./quote-detail";

const STATUS_TONE: Record<QuoteStatus, string> = {
  OPEN: "text-stamp",
  EXPIRED: "text-warn",
  CONVERTED: "text-ink-soft",
  VOIDED: "text-ink-faint line-through",
};

export function QuotesScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Quotes key={business.id} businessId={business.id} tradeName={business.tradeName} />}
    </div>
  );
}

function Quotes({ businessId, tradeName }: { businessId: string; tradeName: string }) {
  const [access, setAccess] = useState<MyAccess | null>(null);
  const [enabled, setEnabled] = useState<boolean | null>(null);
  const [typed, setTyped] = useState("");
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState<QuoteStatus | "ALL">("ALL");
  const [rows, setRows] = useState<{ key: string; list: QuoteSummary[] } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  const [opened, setOpened] = useState<QuoteDetail | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const timer = useRef<number | undefined>(undefined);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.capabilities(businessId)]).then(
      ([found, capabilities]) => {
        if (!active) return;
        setAccess(found);
        setEnabled(capabilities.enabled.includes("WHOLESALE"));
      },
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const key = `${search}|${status}|${revision}`;
  useEffect(() => {
    if (!enabled) return;
    let active = true;
    api.quotes(businessId, { q: search || undefined, status: status === "ALL" ? undefined : status }).then(
      (list) => active && setRows({ key, list }),
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, enabled, search, status, key]);

  // A quote can be opened from a link, as after saving one at the counter.
  useEffect(() => {
    const id = new URLSearchParams(window.location.search).get("id");
    if (!id || !enabled) return;
    let active = true;
    api.quote(businessId, id).then(
      (quote) => active && setOpened(quote),
      () => undefined,
    );
    return () => {
      active = false;
    };
  }, [businessId, enabled]);

  useEffect(() => {
    if (!notice) return;
    const id = window.setTimeout(() => setNotice(null), 3200);
    return () => window.clearTimeout(id);
  }, [notice]);

  if (failure && !rows) return <Page><FormProblem message={failure} /></Page>;
  if (!access || enabled === null)
    return (
      <Page>
        <Loading />
      </Page>
    );
  if (!enabled) return <Unavailable title="Las proformas están apagadas" detail="Las proformas y los precios por mayor son un extra. Pídelo para activarlo en tu plan." />;

  const can = (permission: string) => access.owner || permission in access.permissions;
  const shown = rows?.key === key ? rows.list : null;

  const open = async (id: string) => {
    try {
      setOpened(await api.quote(businessId, id));
    } catch (reason) {
      setNotice(errorMessage(reason));
    }
  };

  return (
    <Page>
      <PageHeader area="Operación" title="Proformas" lead="Precios que ofreces a un cliente. No son comprobante y no apartan stock." />

      <Toolbar className="space-y-2.5">
        <div className="relative">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-soft" aria-hidden />
          <input
            type="search"
            value={typed}
            onChange={(event) => {
              setTyped(event.target.value);
              window.clearTimeout(timer.current);
              const value = event.target.value.trim();
              timer.current = window.setTimeout(() => setSearch(value), 220);
            }}
            aria-label="Buscar proforma por número, cliente o celular"
            placeholder="Número, cliente o celular"
            className="h-10 w-full rounded-lg border border-rule bg-shelf-raised pr-3 pl-9 text-[15px] outline-none placeholder:text-ink-faint focus:border-ink-soft"
          />
        </div>
        <FilterChips
          label="Filtrar por estado"
          value={status}
          onChange={setStatus}
          chips={[{ value: "ALL" as const, label: "Todas" }, ...QUOTE_STATUSES.map((value) => ({ value, label: quoteStatusLabel(value) }))]}
        />
      </Toolbar>

      {!shown ? (
        <Loading shape="list" />
      ) : shown.length === 0 ? (
        search || status !== "ALL" ? (
          <Empty title="Ninguna proforma coincide" detail="Prueba con otro número o nombre, o quita el filtro." />
        ) : (
          <Empty
            title="Aún no hay proformas"
            detail={
              <>
                Arma la venta en{" "}
                <Link href="/" className="font-semibold text-ink underline underline-offset-4">
                  Vender
                </Link>{" "}
                y elige “Guardar como proforma”.
              </>
            }
          />
        )
      ) : (
        <ul className="mt-2 divide-y divide-rule-soft">
          {shown.map((row) => (
            <li key={row.id}>
              <button
                type="button"
                onClick={() => void open(row.id)}
                className="grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-6 py-3.5 text-left transition-colors hover:bg-shelf sm:-mx-3 sm:px-3"
              >
                <span className="min-w-0">
                  <span className="block truncate font-medium">{row.customerName || "Sin nombre"}</span>
                  <span className="block truncate text-[13px] text-ink-soft">
                    <span className="font-mono">{row.code}</span> · <span className={`font-semibold ${STATUS_TONE[row.status]}`}>{quoteStatusLabel(row.status)}</span>
                    {(row.status === "OPEN" || row.status === "EXPIRED") && ` · hasta el ${formatDate(row.validUntil)}`}
                  </span>
                </span>
                <span className="font-mono font-semibold tabular">{formatMoney(row.totalCents)}</span>
              </button>
            </li>
          ))}
        </ul>
      )}

      <Notice message={notice} />

      <Sheet open={opened !== null} title={opened ? `Proforma ${opened.code}` : "Proforma"} onClose={() => setOpened(null)}>
        {opened && (
          <QuoteCard
            key={`${opened.id}-${opened.status}`}
            businessId={businessId}
            tradeName={tradeName}
            quote={opened}
            canQuote={can("QUOTES_CREATE")}
            canSell={can("SALES_SELL")}
            onChanged={(next, message) => {
              setOpened(next);
              setNotice(message);
              setRevision((value) => value + 1);
            }}
          />
        )}
      </Sheet>
    </Page>
  );
}
