"use client";

import { RecordFields } from "@/components/fields/record-fields";
import { Empty, Loading, Notice, Page, Toolbar } from "@/components/ui/page";
import { MessageCircle, Pencil, Search, UserPlus } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { TABLE_WIDTH, useMedia } from "@/components/ui/media";
import { FilterChips, PlainHeader, SortHeader, SortMenu } from "@/components/ui/table";
import { Chips, FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { Sheet } from "@/components/sheet";
import { methodLabel, PAYMENT_METHODS } from "@/domain/counter";
import { daysOwed, owedLabel, paymentProblem, reminderText, whatsappLink } from "@/domain/customers";
import { formatMoney, parseMoney } from "@/domain/money";
import {
  api,
  errorMessage,
  newIdempotencyKey,
  type CreditStatement,
  type CustomerDetail,
  type CustomerSummary,
  type MyAccess,
  type PaymentMethod,
  type Permission,
} from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { CustomerForm } from "./customer-form";

const dayAndTime = new Intl.DateTimeFormat("es-PE", { dateStyle: "medium", timeStyle: "short", timeZone: "America/Lima" });

/** The server returns at most this many customers per search (CustomerUseCases.SEARCH_LIMIT). */
const CUSTOMER_LIST_LIMIT = 100;

export function CustomersScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Customers key={business.id} businessId={business.id} tradeName={business.tradeName} />}
    </div>
  );
}

interface Place {
  access: MyAccess;
  branchId: string | null;
}

function Customers({ businessId, tradeName }: { businessId: string; tradeName: string }) {
  const [place, setPlace] = useState<Place | null>(null);
  const [typed, setTyped] = useState("");
  const [search, setSearch] = useState("");
  const [onlyOwing, setOnlyOwing] = useState(false);
  const [sort, setSort] = useState<CustomerSort>("NAME");
  const [list, setList] = useState<{ key: string; items: CustomerSummary[] } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  const [viewingId, setViewingId] = useState<string | null>(null);
  const [form, setForm] = useState<{ customer: CustomerDetail | null } | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  /** Kinds of customer, only with the WHOLESALE extra; empty without it. */
  const [types, setTypes] = useState<{ id: string; name: string }[]>([]);
  const [typeFilter, setTypeFilter] = useState("ALL");
  const timer = useRef<number | undefined>(undefined);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId)]).then(
      ([access, branches]) => {
        if (!active) return;
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        setPlace({ access, branchId: (allowed.find((branch) => branch.main) ?? allowed[0])?.id ?? null });
        api.capabilities(businessId).then(
          (capabilities) => {
            if (!active || !capabilities.enabled.includes("WHOLESALE")) return;
            api.customerTypes(businessId).then(
              (found) => active && setTypes(found.map((type) => ({ id: type.id, name: type.name }))),
              () => undefined,
            );
          },
          () => undefined,
        );
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const key = `${search}|${onlyOwing}|${sort}|${typeFilter}|${revision}`;
  useEffect(() => {
    let active = true;
    api.customers(businessId, search, { owing: onlyOwing, sort, customerTypeId: typeFilter === "ALL" ? undefined : typeFilter }).then(
      (items) => {
        if (active) setList({ key, items });
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, search, onlyOwing, sort, typeFilter, key]);

  useEffect(() => {
    if (!notice) return;
    const id = window.setTimeout(() => setNotice(null), 2800);
    return () => window.clearTimeout(id);
  }, [notice]);

  const can = (permission: Permission) => Boolean(place && (place.access.owner || permission in place.access.permissions));
  const shown = list?.key === key ? list.items : null;
  const owed = shown?.reduce((sum, item) => sum + item.balanceCents, 0) ?? 0;

  return (
    <Page>
      <div className="flex items-end justify-between gap-3">
        <div className="min-w-0">
          <div>
          <p className="font-mono text-[11px] tracking-[0.12em] text-ink-faint uppercase">Personas</p>
          <h1 className="mt-1 font-display text-[1.75rem] leading-tight font-semibold sm:text-[2rem]">Clientes</h1>
        </div>
          {owed > 0 && (
            <p className="mt-1 text-ink-mid">
              Te deben <strong className="tabular">{formatMoney(owed)}</strong>
              {search || onlyOwing ? " en esta lista" : ""}
            </p>
          )}
        </div>
        {(can("SALES_SELL") || can("CREDIT_AUTHORIZE")) && (
          <button
            type="button"
            onClick={() => setForm({ customer: null })}
            className="inline-flex h-10 shrink-0 items-center gap-2 rounded-lg bg-sign px-4 text-sm font-semibold text-on-sign transition-colors hover:bg-sign-pressed"
          >
            <UserPlus className="size-4" aria-hidden />
            Nuevo
          </button>
        )}
      </div>

      <Toolbar className="space-y-2.5">
        <div className="relative">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-faint" aria-hidden />
          <input
            type="search"
            value={typed}
            onChange={(event) => {
              setTyped(event.target.value);
              window.clearTimeout(timer.current);
              const value = event.target.value.trim();
              timer.current = window.setTimeout(() => setSearch(value), 220);
            }}
            aria-label="Buscar por nombre, apellido, celular o documento"
            placeholder="Buscar por nombre, celular o documento"
            className="h-10 w-full rounded-lg border border-rule bg-shelf-raised pr-3 pl-9 text-[15px] outline-none placeholder:text-ink-faint focus:border-ink-soft"
          />
        </div>
        <div className="flex items-center justify-between gap-2">
          <FilterChips
            label="Filtrar clientes"
            value={onlyOwing ? "OWING" : "ALL"}
            onChange={(value) => setOnlyOwing(value === "OWING")}
            chips={[
              { value: "ALL", label: "Todos" },
              { value: "OWING", label: "Solo los que deben" },
            ]}
          />
          <SortMenu options={CUSTOMER_SORTS} value={sort} onChange={setSort} />
        </div>
        {types.length > 0 && (
          <FilterChips
            label="Filtrar por tipo de cliente"
            value={typeFilter}
            onChange={setTypeFilter}
            chips={[{ value: "ALL", label: "Todos los tipos" }, ...types.map((type) => ({ value: type.id, label: type.name }))]}
          />
        )}
      </Toolbar>

      {failure && <FormProblem message={failure} />}
      {!shown && !failure && <Loading shape="list" />}
      {shown && shown.length === 0 && (
        <Empty
          title={search || onlyOwing ? "Nadie con ese dato" : "Tu cuaderno de clientes está vacío"}
          detail={search || onlyOwing ? "Prueba con otro nombre, celular o documento." : "Se anotan solos cuando fías desde el mostrador, o con Nuevo."}
        />
      )}
      {shown && shown.length > 0 && <CustomerList customers={shown} sort={sort} onSort={setSort} onOpen={setViewingId} />}
      {shown && shown.length >= CUSTOMER_LIST_LIMIT && (
        <p className="mt-4 text-center text-sm text-ink-soft">
          Se muestran los primeros {CUSTOMER_LIST_LIMIT}. Escribe un nombre, celular o documento para encontrar a los demás.
        </p>
      )}

      <Notice message={notice} />

      <Sheet open={viewingId !== null && !form} title="Cliente" onClose={() => setViewingId(null)}>
        {viewingId && place && (
          <CustomerCard
            key={`${viewingId}|${revision}`}
            businessId={businessId}
            customerId={viewingId}
            tradeName={tradeName}
            branchId={place.branchId}
            canReceive={can("SALES_SELL")}
            canEdit={can("CREDIT_AUTHORIZE")}
            onEdit={(customer) => setForm({ customer })}
            onPaid={(message) => {
              setRevision((value) => value + 1);
              setNotice(message);
            }}
          />
        )}
      </Sheet>

      <Sheet open={form !== null} title={form?.customer ? "Editar cliente" : "Nuevo cliente"} onClose={() => setForm(null)}>
        {form && (
          <CustomerForm
            businessId={businessId}
            customer={form.customer}
            canSetLimit={can("CREDIT_AUTHORIZE")}
            types={types}
            canSetType={can("PRICES_WHOLESALE_MANAGE")}
            startName={form.customer ? undefined : typed.trim()}
            onSaved={(customerId) => {
              setForm(null);
              setViewingId(customerId);
              setRevision((value) => value + 1);
              setNotice("Cliente guardado");
            }}
          />
        )}
      </Sheet>
    </Page>
  );
}

interface CustomerCardProps {
  businessId: string;
  customerId: string;
  tradeName: string;
  branchId: string | null;
  canReceive: boolean;
  canEdit: boolean;
  onEdit: (customer: CustomerDetail) => void;
  onPaid: (message: string) => void;
}

/** Everything about one customer's account: what they owe, since when, and every movement. */
function CustomerCard({ businessId, customerId, tradeName, branchId, canReceive, canEdit, onEdit, onPaid }: CustomerCardProps) {
  const [loaded, setLoaded] = useState<{ customer: CustomerDetail; statement: CreditStatement } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [paying, setPaying] = useState(false);

  useEffect(() => {
    let active = true;
    Promise.all([api.customer(businessId, customerId), api.customerCredit(businessId, customerId)]).then(
      ([customer, statement]) => {
        if (active) setLoaded({ customer, statement });
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, customerId]);

  if (failure) return <div className="p-5"><FormProblem message={failure} /></div>;
  if (!loaded) return <div className="p-6"><Loading shape="block" /></div>;

  const { customer, statement } = loaded;
  const owes = statement.balanceCents > 0;
  const since = owedLabel(daysOwed(statement.owedSince));

  return (
    <div className="space-y-5 px-5 py-4">
      <div>
        <h2 className="font-display text-3xl leading-tight font-semibold">{customer.displayName}</h2>
        <p className="text-sm text-ink-soft">
          {[customer.phone, customer.documentNumber ? `${customer.documentType} ${customer.documentNumber}` : null, customer.note].filter(Boolean).join(" · ") ||
            "Sin datos de contacto"}
        </p>
      </div>

      <section aria-label="Saldo" className="rounded-xl border border-rule bg-shelf-raised shadow-lift p-4">
        <p className="text-sm font-semibold text-ink-soft">{owes ? "Debe" : "No debe nada"}</p>
        <p className={`font-display text-[3rem] leading-none font-semibold ${owes ? "text-danger" : ""}`}>{formatMoney(statement.balanceCents)}</p>
        {since && <p className="mt-1 font-semibold text-warn">{since}</p>}
        {customer.creditLimitCents != null && <p className="mt-1 text-sm text-ink-soft">Límite de fiado: {formatMoney(customer.creditLimitCents)}</p>}
      </section>

      <div className="flex flex-wrap gap-2">
        {owes && canReceive && branchId && (
          <button type="button" onClick={() => setPaying(true)} className="h-12 rounded-xl bg-ink px-4 font-semibold text-counter">
            Registrar abono
          </button>
        )}
        {owes && customer.phone && (
          <a
            href={whatsappLink(customer.phone, reminderText(customer.displayName, statement.balanceCents, statement.owedSince, tradeName))}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex h-12 items-center gap-2 rounded-xl border border-rule-strong px-4 font-semibold"
          >
            <MessageCircle className="size-5" aria-hidden />
            Recordar por WhatsApp
          </a>
        )}
        {canEdit && (
          <button type="button" onClick={() => onEdit(customer)} className="inline-flex h-12 items-center gap-2 rounded-xl border border-rule-strong px-4 font-semibold">
            <Pencil className="size-4" aria-hidden />
            Editar
          </button>
        )}
      </div>

      {paying && branchId && (
        <PaymentForm
          businessId={businessId}
          customerId={customer.id}
          branchId={branchId}
          balanceCents={statement.balanceCents}
          onCancel={() => setPaying(false)}
          onPaid={(balance) => onPaid(balance === 0 ? "Deuda pagada" : `Abono registrado. Debe ${formatMoney(balance)}`)}
        />
      )}

      <RecordFields businessId={businessId} entity="customers" recordId={customerId} canEdit={canEdit} />

      <section aria-label="Movimientos" className="paper-shadow">
        <div className="torn-paper px-4 pt-5 pb-6">
          <h3 className="font-mono text-xs text-paper-ink-soft">CUENTA DEL CLIENTE</h3>
          <div className="dashed-rule mt-2" />
          {statement.movements.length === 0 && <p className="pt-3 text-sm text-paper-ink-soft">Todavía no tiene movimientos.</p>}
          <ol>
            {statement.movements.map((movement) => (
              <li key={movement.id} className="border-b border-dashed border-paper-rule py-2.5 last:border-b-0">
                <div className="flex items-baseline justify-between gap-3">
                  <span className="font-semibold">
                    {movement.type === "CHARGE"
                      ? `Fiado · ${movement.saleCode}`
                      : movement.type === "REVERSAL"
                        ? "Abono que no llegó"
                        : movement.type === "RETURN"
                          ? "Devolución de mercadería"
                        : `Abono · ${methodLabel(movement.method as PaymentMethod)}${movement.walletConfirmed ? "" : " · por confirmar"}`}
                  </span>
                  <span className={`font-mono font-semibold tabular ${movement.type === "PAYMENT" || movement.type === "RETURN" ? "text-paper-stamp" : ""}`}>
                    {movement.type === "PAYMENT" || movement.type === "RETURN" ? "−" : "+"}
                    {formatMoney(movement.amountCents)}
                  </span>
                </div>
                <div className="flex items-baseline justify-between gap-3 text-xs text-paper-ink-soft">
                  <span className="min-w-0">
                    {dayAndTime.format(new Date(movement.recordedAt))}
                    {movement.recordedByName ? ` · ${movement.recordedByName}` : ""}
                    {movement.note ? ` · ${movement.note}` : ""}
                  </span>
                  <span className="shrink-0 font-mono tabular">debe {formatMoney(movement.balanceAfterCents)}</span>
                </div>
              </li>
            ))}
          </ol>
        </div>
      </section>
    </div>
  );
}

interface PaymentFormProps {
  businessId: string;
  customerId: string;
  branchId: string;
  balanceCents: number;
  onCancel: () => void;
  onPaid: (balanceCents: number) => void;
}

function PaymentForm({ businessId, customerId, branchId, balanceCents, onCancel, onPaid }: PaymentFormProps) {
  const [amount, setAmount] = useState("");
  const [method, setMethod] = useState<PaymentMethod>("CASH");
  const [note, setNote] = useState("");
  const [seen, setSeen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  const wallet = method === "YAPE" || method === "PLIN";

  return (
    <form
      aria-label="Registrar abono"
      className="space-y-4 rounded-xl bg-shelf p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        const cents = parseMoney(amount);
        const invalid = paymentProblem(cents, balanceCents);
        if (invalid || cents === null) {
          setProblem(invalid);
          return;
        }
        setBusy(true);
        setProblem(null);
        try {
          const result = await api.payCustomer(
            businessId,
            customerId,
            { branchId, method, amountCents: cents, note: note.trim() || undefined, walletConfirmed: wallet && seen },
            key,
          );
          onPaid(result.balanceCents);
        } catch (reason) {
          setProblem(errorMessage(reason));
        } finally {
          setBusy(false);
        }
      }}
    >
      <div className="flex items-end gap-2">
        <div className="min-w-0 flex-1">
          <TextField label="¿Cuánto paga?" value={amount} onChange={(event) => setAmount(event.target.value.replace(/[^\d.,]/g, ""))} inputMode="decimal" autoComplete="off" autoFocus />
        </div>
        <button type="button" onClick={() => setAmount((balanceCents / 100).toFixed(2))} className="h-12 rounded-lg border border-rule-strong px-3 font-semibold">
          Todo
        </button>
      </div>
      <Chips legend="¿Cómo paga?" options={PAYMENT_METHODS.map((option) => ({ value: option.id, label: option.label }))} value={method} onChange={setMethod} />
      {wallet && (
        <label className="flex min-h-13 items-center gap-3 rounded-lg bg-notebook-wash px-3 py-2 text-sm font-semibold text-notebook">
          <input type="checkbox" checked={seen} onChange={(event) => setSeen(event.target.checked)} className="size-5 shrink-0 accent-[var(--notebook)]" />
          Ya vi el pago en el celular del negocio
        </label>
      )}
      <TextField label="Nota (opcional)" value={note} onChange={(event) => setNote(event.target.value)} maxLength={200} placeholder="Ej.: pagó su hija" autoComplete="off" />
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        Registrar abono
      </PrimaryButton>
      <button type="button" onClick={onCancel} className="h-11 w-full font-semibold underline underline-offset-4">
        Cancelar
      </button>
    </form>
  );
}

type CustomerSort = "NAME" | "DEBT_HIGH";

const CUSTOMER_SORTS: { value: CustomerSort; label: string }[] = [
  { value: "NAME", label: "Nombre, de la A a la Z" },
  { value: "DEBT_HIGH", label: "Quien debe más primero" },
];

function contactOf(customer: CustomerSummary): string {
  return [customer.phone, customer.documentNumber ? `${customer.documentType} ${customer.documentNumber}` : null].filter(Boolean).join(" · ");
}

/** Customers as a table on a computer (name, contact, limit, debt) and as a compact list on a phone. */
function CustomerList({ customers, sort, onSort, onOpen }: { customers: CustomerSummary[]; sort: CustomerSort; onSort: (sort: CustomerSort) => void; onOpen: (id: string) => void }) {
  const wide = useMedia(TABLE_WIDTH);
  if (!wide) {
    return (
      <ul className="divide-y divide-rule-soft">
        {customers.map((customer) => (
          <li key={customer.id}>
            <button type="button" onClick={() => onOpen(customer.id)} className="grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 py-3 text-left">
              <span className="min-w-0">
                <span className="block font-medium break-words">{customer.displayName}</span>
                <span className="block truncate text-[13px] text-ink-soft">{contactOf(customer) || "Sin datos de contacto"}</span>
              </span>
              <span className="text-right">
                <span className={`block font-mono text-[15px] font-semibold tabular ${customer.balanceCents > 0 ? "text-danger" : "text-ink-faint"}`}>
                  {formatMoney(customer.balanceCents)}
                </span>
                {customer.creditLimitCents != null && <span className="text-xs text-ink-soft">Límite {formatMoney(customer.creditLimitCents)}</span>}
              </span>
            </button>
          </li>
        ))}
      </ul>
    );
  }
  return (
    <table className="w-full text-sm">
      <caption className="sr-only">Clientes</caption>
      <thead className="border-b border-rule">
        <tr>
          <SortHeader label="Cliente" active={sort === "NAME"} direction="ascending" onSort={() => onSort("NAME")} />
          <PlainHeader>Contacto</PlainHeader>
          <PlainHeader align="right">Límite</PlainHeader>
          <SortHeader label="Debe" align="right" active={sort === "DEBT_HIGH"} direction="descending" onSort={() => onSort(sort === "DEBT_HIGH" ? "NAME" : "DEBT_HIGH")} />
        </tr>
      </thead>
      <tbody>
        {customers.map((customer) => (
          <tr key={customer.id} onClick={() => onOpen(customer.id)} className="cursor-pointer border-b border-rule-soft transition-colors hover:bg-shelf">
            <td className="max-w-0 px-3 py-2.5">
              <button type="button" onClick={(event) => (event.stopPropagation(), onOpen(customer.id))} className="block w-full truncate text-left font-medium outline-offset-2">
                {customer.displayName}
              </button>
            </td>
            <td className="px-3 py-2.5 text-ink-soft">{contactOf(customer) || "—"}</td>
            <td className="px-3 py-2.5 text-right font-mono text-ink-mid tabular">{customer.creditLimitCents != null ? formatMoney(customer.creditLimitCents) : "—"}</td>
            <td className={`px-3 py-2.5 text-right font-mono font-semibold tabular ${customer.balanceCents > 0 ? "text-danger" : "text-ink-faint"}`}>{formatMoney(customer.balanceCents)}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
