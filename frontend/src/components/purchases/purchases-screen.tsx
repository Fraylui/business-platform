"use client";

import { LoaderCircle, PackagePlus, Pencil, Search, Truck } from "lucide-react";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { TABLE_WIDTH, useMedia } from "@/components/ui/media";
import { PageHeader } from "@/components/ui/page";
import { PlainHeader } from "@/components/ui/table";
import { Chips, FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { Sheet } from "@/components/sheet";
import { methodLabel, PAYMENT_METHODS } from "@/domain/counter";
import { formatDate } from "@/domain/inventory";
import { formatMoney, parseMoney } from "@/domain/money";
import { dueLabel, paidLabel } from "@/domain/purchases";
import {
  api,
  errorMessage,
  newIdempotencyKey,
  type MyAccess,
  type Payable,
  type PaymentMethod,
  type Permission,
  type PurchaseDetail,
  type PurchaseSummary,
  type SupplierDetail,
  type SupplierSummary,
} from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { PurchaseForm } from "./purchase-form";
import { SupplierForm } from "./supplier-form";

type Tab = "purchases" | "payables" | "suppliers";

const DOCUMENT_LABELS: Record<string, string> = { INVOICE: "Factura", RECEIPT: "Boleta", DELIVERY_NOTE: "Guía", SALE_NOTE: "Nota de venta" };

export function PurchasesScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Purchases key={business.id} businessId={business.id} />}
    </div>
  );
}

interface Place {
  access: MyAccess;
  branchId: string | null;
  recoversTax: boolean;
}

function Purchases({ businessId }: { businessId: string }) {
  const [place, setPlace] = useState<Place | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [tab, setTab] = useState<Tab>("purchases");
  const [revision, setRevision] = useState(0);
  const [registering, setRegistering] = useState(false);
  const [viewing, setViewing] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId), api.purchaseSettings(businessId).catch(() => ({ usesTaxCredit: false }))]).then(
      ([access, branches, settings]) => {
        if (!active) return;
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        setPlace({ access, branchId: (allowed.find((branch) => branch.main) ?? allowed[0])?.id ?? null, recoversTax: Boolean(settings.usesTaxCredit) });
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, revision]);

  useEffect(() => {
    if (!notice) return;
    const id = window.setTimeout(() => setNotice(null), 2800);
    return () => window.clearTimeout(id);
  }, [notice]);

  if (failure) return <main className="mx-auto max-w-3xl px-4 py-8"><FormProblem message={failure} /></main>;
  if (!place) return <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;
  const can = (permission: Permission) => place.access.owner || permission in place.access.permissions;
  if (!can("PURCHASE_VIEW") && !can("PURCHASE_REGISTER")) {
    return (
      <main className="grid min-h-[60dvh] place-items-center px-4 text-center">
        <div>
          <p className="font-display text-2xl font-semibold tracking-tight">Sin acceso a compras</p>
          <p className="mx-auto mt-2 max-w-sm text-ink-mid">Tu rol no puede ver ni registrar compras.</p>
        </div>
      </main>
    );
  }
  const refresh = (message?: string) => {
    setRevision((value) => value + 1);
    if (message) setNotice(message);
  };

  return (
    <main className="mx-auto w-full max-w-5xl px-4 py-6 sm:px-10 sm:py-10">
      <PageHeader area="Catálogo" title="Compras" lead="Lo que te traen los proveedores, lo que les debes y a quién.">
        {can("PURCHASE_REGISTER") && place.branchId && (
          <button
            type="button"
            onClick={() => setRegistering(true)}
            className="inline-flex h-10 shrink-0 items-center gap-2 rounded-lg bg-sign px-4 text-sm font-semibold text-on-sign transition-colors hover:bg-sign-pressed"
          >
            <PackagePlus className="size-4" aria-hidden />
            Nueva compra
          </button>
        )}
      </PageHeader>

      <div role="tablist" aria-label="Secciones de compras" className="mt-6 inline-flex rounded-lg bg-well p-0.5">
        {(
          [
            ["purchases", "Compras"],
            ["payables", "Por pagar"],
            ["suppliers", "Proveedores"],
          ] as const
        ).map(([value, label]) => (
          <button
            key={value}
            type="button"
            role="tab"
            aria-selected={tab === value}
            onClick={() => setTab(value)}
            className={`h-9 rounded-md px-4 text-sm transition-colors ${tab === value ? "bg-shelf-raised font-medium text-ink shadow-lift" : "text-ink-soft hover:text-ink"}`}
          >
            {label}
          </button>
        ))}
      </div>

      {tab === "purchases" && place.branchId && <PurchaseList key={revision} businessId={businessId} branchId={place.branchId} onOpen={setViewing} />}
      {tab === "payables" && <Payables key={revision} businessId={businessId} onOpen={setViewing} />}
      {tab === "suppliers" && <Suppliers key={revision} businessId={businessId} canEdit={can("PURCHASE_REGISTER")} onSaved={() => refresh("Proveedor guardado")} />}

      {can("BUSINESS_CONFIGURE") && (
        <label className="mt-8 flex items-start gap-3 border-t border-rule pt-4">
          <input
            type="checkbox"
            checked={place.recoversTax}
            onChange={async (event) => {
              try {
                await api.changePurchaseSettings(businessId, event.target.checked);
                refresh("Ajuste guardado");
              } catch (reason) {
                setNotice(errorMessage(reason));
              }
            }}
            className="mt-0.5 size-5 shrink-0 accent-[var(--sign)]"
          />
          <span>
            <span className="block font-semibold">Este negocio usa crédito fiscal del IGV</span>
            <span className="block text-sm text-ink-soft">Si lo marcas, lo comprado con factura entra al stock sin IGV. En el Nuevo RUS se deja sin marcar. Confírmalo con tu contador.</span>
          </span>
        </label>
      )}

      {notice && (
        <p role="status" className="fixed inset-x-4 bottom-5 z-50 mx-auto max-w-sm rounded-xl bg-ink px-4 py-3 text-center font-semibold text-counter shadow-float">
          {notice}
        </p>
      )}

      <Sheet open={registering} title="Nueva compra" onClose={() => setRegistering(false)}>
        {registering && place.branchId && (
          <PurchaseForm
            businessId={businessId}
            branchId={place.branchId}
            recoversTax={place.recoversTax}
            canChangePrice={can("PRICE_CHANGE")}
            canSeeCosts={can("COST_VIEW")}
            canTakeFromRegister={can("CASH_OPERATE")}
            onSaved={(purchase) => {
              setRegistering(false);
              refresh(`Compra ${purchase.code} registrada`);
              setViewing(purchase.id);
            }}
          />
        )}
      </Sheet>

      <Sheet open={viewing !== null && !registering} title="Compra" onClose={() => setViewing(null)}>
        {viewing && place.branchId && (
          <PurchaseCard
            key={`${viewing}|${revision}`}
            businessId={businessId}
            purchaseId={viewing}
            branchId={place.branchId}
            canPay={can("PURCHASE_REGISTER")}
            canTakeFromRegister={can("CASH_OPERATE")}
            onPaid={(owed) => refresh(owed === 0 ? "Compra pagada" : `Pago registrado. Falta ${formatMoney(owed)}`)}
          />
        )}
      </Sheet>
    </main>
  );
}

function PurchaseList({ businessId, branchId, onOpen }: { businessId: string; branchId: string; onOpen: (id: string) => void }) {
  const [items, setItems] = useState<PurchaseSummary[] | null>(null);
  useEffect(() => {
    let active = true;
    api.branchPurchases(businessId, branchId).then(
      (list) => {
        if (active) setItems(list);
      },
      () => {
        if (active) setItems([]);
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId]);

  if (!items) return <LoaderCircle className="mx-auto mt-10 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;
  if (items.length === 0) {
    return (
      <div className="mx-auto mt-10 max-w-sm text-center">
        <p className="font-display text-3xl font-semibold">Aún no hay compras</p>
        <p className="mt-1 text-ink-mid">Registra lo que te trae cada proveedor y el stock sube solo.</p>
      </div>
    );
  }
  return <PurchaseRows items={items} onOpen={onOpen} />;
}

/** Each purchase with its supplier, date, total and what is still owed. */
function PurchaseRows({ items, onOpen }: { items: PurchaseSummary[]; onOpen: (id: string) => void }) {
  const wide = useMedia(TABLE_WIDTH);
  if (!wide) {
    return (
      <ul className="mt-3 divide-y divide-rule-soft">
        {items.map((item) => (
          <li key={item.id}>
            <button type="button" onClick={() => onOpen(item.id)} className="grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 py-3 text-left">
              <span className="min-w-0">
                <span className="block font-medium break-words">{item.supplierName ?? "Sin proveedor"}</span>
                <span className="block text-[13px] text-ink-soft">
                  {formatDate(item.purchasedOn)} · <span className="font-mono">{item.code}</span>
                  {item.withoutDocument ? " · sin comprobante" : ""}
                </span>
              </span>
              <span className="text-right">
                <span className="block font-mono text-[15px] font-semibold tabular">{formatMoney(item.totalCents)}</span>
                {item.owedCents > 0 && <span className="text-[13px] font-medium text-warn">Debes {formatMoney(item.owedCents)}</span>}
              </span>
            </button>
          </li>
        ))}
      </ul>
    );
  }
  return (
    <table className="mt-4 w-full text-sm">
      <caption className="sr-only">Compras de la sucursal</caption>
      <thead className="border-b border-rule">
        <tr>
          <PlainHeader>Fecha</PlainHeader>
          <PlainHeader>Proveedor</PlainHeader>
          <PlainHeader>Código</PlainHeader>
          <PlainHeader align="right">Total</PlainHeader>
          <PlainHeader align="right">Por pagar</PlainHeader>
        </tr>
      </thead>
      <tbody>
        {items.map((item) => (
          <tr key={item.id} onClick={() => onOpen(item.id)} className="cursor-pointer border-b border-rule-soft transition-colors hover:bg-shelf">
            <td className="px-3 py-2.5 font-mono text-[13px] whitespace-nowrap text-ink-soft tabular">{formatDate(item.purchasedOn)}</td>
            <td className="max-w-0 px-3 py-2.5">
              <button type="button" onClick={(event) => (event.stopPropagation(), onOpen(item.id))} className="block w-full truncate text-left font-medium outline-offset-2">
                {item.supplierName ?? "Sin proveedor"}
              </button>
              {item.withoutDocument && <span className="block text-[13px] text-ink-soft">Sin comprobante</span>}
            </td>
            <td className="px-3 py-2.5 font-mono text-[13px] text-ink-soft">{item.code}</td>
            <td className="px-3 py-2.5 text-right font-mono font-semibold tabular">{formatMoney(item.totalCents)}</td>
            <td className={`px-3 py-2.5 text-right font-mono tabular ${item.owedCents > 0 ? "font-semibold text-warn" : "text-ink-faint"}`}>
              {item.owedCents > 0 ? formatMoney(item.owedCents) : "Pagada"}
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function Payables({ businessId, onOpen }: { businessId: string; onOpen: (id: string) => void }) {
  const [items, setItems] = useState<Payable[] | null>(null);
  useEffect(() => {
    let active = true;
    api.payables(businessId).then(
      (list) => {
        if (active) setItems(list);
      },
      () => {
        if (active) setItems([]);
      },
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  if (!items) return <LoaderCircle className="mx-auto mt-10 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;
  const total = items.reduce((sum, item) => sum + item.owedCents, 0);
  if (items.length === 0) return <p className="mt-10 text-center text-ink-mid">No le debes nada a ningún proveedor.</p>;
  const overdue = items.filter((item) => item.overdue).reduce((sum, item) => sum + item.owedCents, 0);
  return (
    <>
      <div className="mt-6 flex flex-wrap items-end gap-x-10 gap-y-3 border-b border-rule pb-6">
        <div>
          <p className="text-sm text-ink-soft">Debes en total</p>
          <p className="mt-1 font-display text-[2.5rem] leading-none font-semibold">{formatMoney(total)}</p>
        </div>
        {overdue > 0 && (
          <p className="text-sm text-ink-soft">
            Vencido <span className="ml-1 font-mono font-semibold text-danger tabular">{formatMoney(overdue)}</span>
          </p>
        )}
      </div>
      <ul className="mt-1 divide-y divide-rule-soft">
        {items.map((item) => (
          <li key={item.purchaseId}>
            <button type="button" onClick={() => onOpen(item.purchaseId)} className="grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 py-3 text-left transition-colors hover:bg-shelf sm:-mx-3 sm:px-3">
              <span className="min-w-0">
                <span className="block font-medium break-words">{item.supplierName ?? "Sin proveedor"}</span>
                <span className="mt-0.5 flex flex-wrap items-center gap-2 text-[13px] text-ink-soft">
                  <span
                    className={`inline-flex h-5 items-center rounded-full px-2 text-xs font-medium ${
                      item.overdue ? "bg-danger/10 text-danger" : item.dueOn && item.daysToDue <= 3 ? "bg-warn-wash text-warn" : "bg-well text-ink-mid"
                    }`}
                  >
                    {item.dueOn ? dueLabel(item.daysToDue, item.overdue) : "Sin vencimiento"}
                  </span>
                  <span className="font-mono">{item.code}</span>
                </span>
              </span>
              <span className="font-mono text-[15px] font-semibold tabular">{formatMoney(item.owedCents)}</span>
            </button>
          </li>
        ))}
      </ul>
    </>
  );
}

function Suppliers({ businessId, canEdit, onSaved }: { businessId: string; canEdit: boolean; onSaved: () => void }) {
  const [typed, setTyped] = useState("");
  const [items, setItems] = useState<SupplierSummary[] | null>(null);
  const [form, setForm] = useState<{ supplier: SupplierDetail | null } | null>(null);
  const text = typed.trim();

  useEffect(() => {
    let active = true;
    const timer = window.setTimeout(() => {
      api.suppliers(businessId, text).then(
        (list) => {
          if (active) setItems(list);
        },
        () => {
          if (active) setItems([]);
        },
      );
    }, 180);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [businessId, text]);

  return (
    <>
      <div className="mt-3 flex gap-2">
        <div className="relative min-w-0 flex-1">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-5 -translate-y-1/2 text-ink-soft" aria-hidden />
          <input
            type="search"
            value={typed}
            onChange={(event) => setTyped(event.target.value)}
            aria-label="Buscar proveedor por nombre, RUC o celular"
            placeholder="Buscar proveedor"
            className="h-12 w-full rounded-xl border border-rule-strong bg-shelf-raised pr-3 pl-10 outline-none focus:border-ink"
          />
        </div>
        {canEdit && (
          <button type="button" onClick={() => setForm({ supplier: null })} className="inline-flex h-12 shrink-0 items-center gap-2 rounded-xl border border-rule-strong px-4 font-semibold">
            <Truck className="size-5" aria-hidden />
            Nuevo
          </button>
        )}
      </div>
      {!items ? (
        <LoaderCircle className="mx-auto mt-10 size-7 animate-spin text-ink-soft" aria-label="Cargando" />
      ) : items.length === 0 ? (
        <p className="mt-10 text-center text-ink-mid">{text ? "Sin resultados." : "Aún no hay proveedores."}</p>
      ) : (
        <ul className="mt-1 divide-y divide-rule">
          {items.map((item) => (
            <li key={item.id} className="flex items-center justify-between gap-3 py-2.5 sm:px-2">
              <span className="min-w-0">
                <span className="block font-semibold break-words">{item.displayName}</span>
                <span className="block text-sm text-ink-soft">
                  {[item.documentNumber ? `${item.documentType} ${item.documentNumber}` : null, item.phone, item.creditDays ? `${item.creditDays} días de crédito` : null]
                    .filter(Boolean)
                    .join(" · ") || "Sin datos de contacto"}
                </span>
              </span>
              <span className="flex shrink-0 items-center gap-2">
                {item.owedCents > 0 && <span className="text-sm font-semibold text-warn tabular">Debes {formatMoney(item.owedCents)}</span>}
                {canEdit && (
                  <button
                    type="button"
                    aria-label={`Editar ${item.displayName}`}
                    onClick={async () => setForm({ supplier: await api.supplier(businessId, item.id) })}
                    className="grid size-11 place-items-center rounded-lg text-ink-soft hover:text-ink"
                  >
                    <Pencil className="size-4" aria-hidden />
                  </button>
                )}
              </span>
            </li>
          ))}
        </ul>
      )}
      <Sheet open={form !== null} title={form?.supplier ? "Editar proveedor" : "Nuevo proveedor"} onClose={() => setForm(null)}>
        {form && (
          <SupplierForm
            businessId={businessId}
            supplier={form.supplier}
            onSaved={() => {
              setForm(null);
              onSaved();
            }}
          />
        )}
      </Sheet>
    </>
  );
}

interface PurchaseCardProps {
  businessId: string;
  purchaseId: string;
  branchId: string;
  canPay: boolean;
  canTakeFromRegister: boolean;
  onPaid: (owedCents: number) => void;
}

function PurchaseCard({ businessId, purchaseId, branchId, canPay, canTakeFromRegister, onPaid }: PurchaseCardProps) {
  const [purchase, setPurchase] = useState<PurchaseDetail | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [paying, setPaying] = useState(false);

  useEffect(() => {
    let active = true;
    api.purchase(businessId, purchaseId).then(
      (detail) => {
        if (active) setPurchase(detail);
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, purchaseId]);

  if (failure) return <div className="p-5"><FormProblem message={failure} /></div>;
  if (!purchase) return <LoaderCircle className="m-8 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;

  const document = purchase.documentType
    ? `${DOCUMENT_LABELS[purchase.documentType]} ${[purchase.documentSeries, purchase.documentNumber].filter(Boolean).join("-")}`
    : "Sin comprobante";

  return (
    <div className="space-y-4 px-5 py-4">
      <div>
        <h2 className="font-display text-3xl leading-tight font-semibold">{purchase.code}</h2>
        <p className="text-sm text-ink-soft">
          {purchase.supplierName ?? "Sin proveedor"} · {formatDate(purchase.purchasedOn)} · {document}
          {purchase.recordedByName ? ` · registró ${purchase.recordedByName}` : ""}
        </p>
      </div>
      <ul className="divide-y divide-rule-soft rounded-xl border border-rule">
        {purchase.lines.map((line) => (
          <li key={line.id} className="flex items-baseline justify-between gap-3 px-3 py-2">
            <span className="min-w-0">
              <span className="block font-semibold">{line.productName}</span>
              <span className="block text-sm text-ink-soft">
                {line.quantity / 1000} × {line.presentationName}
              </span>
            </span>
            <span className="shrink-0 font-mono tabular">{formatMoney(line.totalCents)}</span>
          </li>
        ))}
      </ul>
      <section aria-label="Saldo de la compra" className="rounded-xl border border-rule bg-shelf-raised shadow-lift p-4">
        <p className="flex items-baseline justify-between">
          <span className="font-semibold">Total</span>
          <span className="font-display text-3xl font-semibold tabular">{formatMoney(purchase.totalCents)}</span>
        </p>
        {purchase.taxCents > 0 && <p className="text-sm text-ink-soft">IGV recuperable: {formatMoney(purchase.taxCents)}</p>}
        <p className={`mt-1 font-semibold ${purchase.owedCents > 0 ? "text-warn" : "text-stamp"}`}>{paidLabel(purchase.totalCents, purchase.paidCents)}</p>
        {purchase.owedCents > 0 && purchase.dueOn && <p className="text-sm text-ink-soft">Pagar hasta el {formatDate(purchase.dueOn)}</p>}
      </section>
      {purchase.payments.length > 0 && (
        <ul className="space-y-1 text-sm">
          {purchase.payments.map((payment) => (
            <li key={payment.id} className="flex justify-between gap-3">
              <span>
                {methodLabel(payment.method as PaymentMethod)}
                {payment.fromRegister ? " del cajón" : ""}
                {payment.note ? ` · ${payment.note}` : ""}
              </span>
              <span className="font-mono tabular">{formatMoney(payment.amountCents)}</span>
            </li>
          ))}
        </ul>
      )}
      {purchase.owedCents > 0 && canPay && !paying && (
        <button type="button" onClick={() => setPaying(true)} className="h-12 rounded-xl bg-ink px-4 font-semibold text-counter">
          Registrar pago
        </button>
      )}
      {paying && (
        <SupplierPaymentForm
          businessId={businessId}
          purchaseId={purchase.id}
          branchId={branchId}
          owedCents={purchase.owedCents}
          canTakeFromRegister={canTakeFromRegister}
          onPaid={onPaid}
        />
      )}
    </div>
  );
}

function SupplierPaymentForm(props: { businessId: string; purchaseId: string; branchId: string; owedCents: number; canTakeFromRegister: boolean; onPaid: (owed: number) => void }) {
  const { businessId, purchaseId, branchId, owedCents, canTakeFromRegister, onPaid } = props;
  const [amount, setAmount] = useState((owedCents / 100).toFixed(2));
  const [method, setMethod] = useState<PaymentMethod>("CASH");
  const [fromRegister, setFromRegister] = useState(false);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);

  return (
    <form
      aria-label="Registrar pago al proveedor"
      className="space-y-4 rounded-xl bg-shelf p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        const cents = parseMoney(amount);
        if (cents === null || cents <= 0 || cents > owedCents) {
          setProblem(`Escribe un monto entre S/ 0.01 y ${formatMoney(owedCents)}.`);
          return;
        }
        setBusy(true);
        setProblem(null);
        try {
          const result = await api.payPurchase(businessId, purchaseId, { branchId, method, amountCents: cents, fromRegister: method === "CASH" && fromRegister }, key);
          onPaid(result.owedCents);
        } catch (reason) {
          setProblem(errorMessage(reason));
        } finally {
          setBusy(false);
        }
      }}
    >
      <TextField label="Monto" value={amount} onChange={(event) => setAmount(event.target.value.replace(/[^\d.,]/g, ""))} inputMode="decimal" autoComplete="off" />
      <Chips legend="¿Cómo pagas?" options={PAYMENT_METHODS.map((option) => ({ value: option.id, label: option.label }))} value={method} onChange={setMethod} />
      {method === "CASH" && canTakeFromRegister && (
        <label className="flex min-h-11 items-center gap-3 font-semibold">
          <input type="checkbox" checked={fromRegister} onChange={(event) => setFromRegister(event.target.checked)} className="size-5 accent-[var(--sign)]" />
          El efectivo sale del cajón
        </label>
      )}
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        Registrar pago
      </PrimaryButton>
    </form>
  );
}
