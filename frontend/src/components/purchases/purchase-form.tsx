"use client";

import { LoaderCircle, Plus, Search, Trash2 } from "lucide-react";
import { useEffect, useState } from "react";
import { Chips, FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { PAYMENT_METHODS } from "@/domain/counter";
import { todayInPeru } from "@/domain/inventory";
import { formatMoney, parseMoney } from "@/domain/money";
import { costOf, dueDateFrom, includedTax, marginLabel, suggestedPrice, unitCost } from "@/domain/purchases";
import {
  api,
  errorMessage,
  newIdempotencyKey,
  type PaymentMethod,
  type ProductDetail,
  type ProductSummary,
  type PurchaseDetail,
  type PurchaseInput,
  type SupplierSummary,
} from "@/lib/api";
import { SupplierForm } from "./supplier-form";

type DocumentType = NonNullable<NonNullable<PurchaseInput["document"]>["type"]>;

const DOCUMENTS: { value: DocumentType | "NONE"; label: string }[] = [
  { value: "NONE", label: "Sin comprobante" },
  { value: "INVOICE", label: "Factura" },
  { value: "RECEIPT", label: "Boleta" },
  { value: "DELIVERY_NOTE", label: "Guía" },
  { value: "SALE_NOTE", label: "Nota de venta" },
];

interface Line {
  key: string;
  product: ProductDetail;
  presentationId: string;
  variantId: string | null;
  quantity: string;
  total: string;
  lotCode: string;
  expiresOn: string;
  serials: string;
  acceptPrice: boolean;
  newPrice: string;
}

interface PurchaseFormProps {
  businessId: string;
  branchId: string;
  recoversTax: boolean;
  canChangePrice: boolean;
  canSeeCosts: boolean;
  canTakeFromRegister: boolean;
  onSaved: (purchase: PurchaseDetail) => void;
}

let nextKey = 0;

/** One screen for what a delivery brings: who, which receipt, what came, what it cost and how it is paid. */
export function PurchaseForm({ businessId, branchId, recoversTax, canChangePrice, canSeeCosts, canTakeFromRegister, onSaved }: PurchaseFormProps) {
  const [supplier, setSupplier] = useState<{ id: string; displayName: string; creditDays: number | null } | null>(null);
  const [purchasedOn, setPurchasedOn] = useState(todayInPeru);
  const [documentType, setDocumentType] = useState<DocumentType | "NONE">("NONE");
  const [series, setSeries] = useState("");
  const [number, setNumber] = useState("");
  const [lines, setLines] = useState<Line[]>([]);
  const [paidText, setPaidText] = useState<string | null>(null);
  const [method, setMethod] = useState<PaymentMethod>("CASH");
  const [fromRegister, setFromRegister] = useState(false);
  const [dueOn, setDueOn] = useState<string | null>(null);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key, setKey] = useState(newIdempotencyKey);

  const totalCents = lines.reduce((sum, line) => sum + (parseMoney(line.total) ?? 0), 0);
  const paidCents = paidText === null ? totalCents : (parseMoney(paidText) ?? 0);
  const owedCents = Math.max(0, totalCents - paidCents);
  const taxApplies = recoversTax && documentType === "INVOICE";
  const due = dueOn ?? dueDateFrom(purchasedOn, supplier?.creditDays);

  const change = (lineKey: string, patch: Partial<Line>) => setLines((current) => current.map((line) => (line.key === lineKey ? { ...line, ...patch } : line)));

  const submit = async () => {
    if (lines.length === 0) {
      setProblem("Agrega al menos un producto.");
      return;
    }
    const built = [];
    for (const line of lines) {
      const quantity = Number(line.quantity.replace(",", "."));
      const total = parseMoney(line.total);
      if (!Number.isFinite(quantity) || quantity <= 0 || total === null) {
        setProblem(`Revisa la cantidad y el costo de ${line.product.name}.`);
        return;
      }
      built.push({ line, quantity: Math.round(quantity * 1000), total });
    }
    if (paidCents > totalCents) {
      setProblem("Lo pagado no puede ser mayor que el total.");
      return;
    }
    if (owedCents > 0 && !supplier) {
      setProblem("Para dejar una deuda, elige al proveedor.");
      return;
    }
    const input: PurchaseInput = {
      branchId,
      supplierId: supplier?.id,
      purchasedOn,
      document: documentType === "NONE" ? undefined : { type: documentType, series: series || undefined, number },
      lines: built.map(({ line, quantity, total }) => ({
        productId: line.product.id,
        variantId: line.variantId ?? undefined,
        presentationId: line.presentationId,
        quantity,
        totalCents: total,
        lotCode: line.lotCode || undefined,
        expiresOn: line.expiresOn || undefined,
        serials: line.serials.trim() ? line.serials.split(/\s*\n\s*/).filter(Boolean) : undefined,
      })),
      payment: paidCents > 0 ? { method, amountCents: paidCents, fromRegister: method === "CASH" && fromRegister } : undefined,
      dueOn: owedCents > 0 ? due : undefined,
      note: note || undefined,
      priceChanges: lines
        .filter((line) => line.acceptPrice && parseMoney(line.newPrice) !== null)
        .map((line) => {
          const sold = soldPresentation(line.product);
          return { productId: line.product.id, presentationId: sold.id, seenPriceCents: sold.priceCents, newPriceCents: parseMoney(line.newPrice) ?? sold.priceCents };
        }),
    };
    setBusy(true);
    setProblem(null);
    try {
      const saved = await api.registerPurchase(businessId, input, key);
      setKey(newIdempotencyKey());
      onSaved(saved);
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  return (
    <form
      className="space-y-5 px-5 py-4"
      onSubmit={(event) => {
        event.preventDefault();
        void submit();
      }}
    >
      <SupplierPicker businessId={businessId} supplier={supplier} onPick={setSupplier} />

      <div className="grid gap-3 sm:grid-cols-[auto_minmax(0,1fr)]">
        <label className="text-sm font-semibold">
          Fecha de compra
          <input
            type="date"
            value={purchasedOn}
            max={todayInPeru()}
            onChange={(event) => event.target.value && setPurchasedOn(event.target.value)}
            className="mt-1 block h-12 rounded-lg border border-rule-strong bg-shelf-raised px-3 font-normal"
          />
        </label>
      </div>

      <div className="space-y-2">
        <Chips legend="Comprobante" options={DOCUMENTS} value={documentType} onChange={setDocumentType} />
        {documentType !== "NONE" && (
          <div className="grid grid-cols-[6rem_minmax(0,1fr)] gap-2">
            <TextField label="Serie" value={series} onChange={(event) => setSeries(event.target.value.toUpperCase())} maxLength={4} placeholder="F001" autoComplete="off" />
            <TextField label="Número" value={number} onChange={(event) => setNumber(event.target.value.replace(/\D/g, ""))} maxLength={10} inputMode="numeric" autoComplete="off" />
          </div>
        )}
      </div>

      <section aria-label="Productos de la compra" className="space-y-3">
        <h3 className="font-semibold">Productos</h3>
        {lines.map((line) => (
          <LineEditor
            key={line.key}
            line={line}
            recoversTax={taxApplies}
            canChangePrice={canChangePrice}
            canSeeCosts={canSeeCosts}
            onChange={(patch) => change(line.key, patch)}
            onRemove={() => setLines((current) => current.filter((other) => other.key !== line.key))}
          />
        ))}
        <ProductPicker
          businessId={businessId}
          onPick={(product) => {
            const box = [...product.presentations].sort((first, second) => second.factor - first.factor)[0];
            setLines((current) => [
              ...current,
              {
                key: `line-${(nextKey += 1)}`,
                product,
                presentationId: box.id,
                variantId: product.variants.length > 1 ? product.variants[0].id : null,
                quantity: "1",
                total: "",
                lotCode: "",
                expiresOn: "",
                serials: "",
                acceptPrice: false,
                newPrice: "",
              },
            ]);
          }}
        />
      </section>

      <section aria-label="Pago" className="space-y-3 rounded-xl bg-shelf p-4">
        <p className="flex items-baseline justify-between">
          <span className="font-semibold">Total de la compra</span>
          <span className="font-display text-3xl font-semibold tabular">{formatMoney(totalCents)}</span>
        </p>
        {taxApplies && totalCents > 0 && (
          <p className="text-sm text-ink-soft">
            Incluye {formatMoney(includedTax(totalCents))} de IGV. Al stock entra {formatMoney(costOf(totalCents, true))}.
          </p>
        )}
        <TextField
          label="Pagado ahora"
          hint={owedCents > 0 ? `Queda por pagar ${formatMoney(owedCents)}` : "Se paga completa"}
          value={paidText ?? (totalCents / 100).toFixed(2)}
          onChange={(event) => setPaidText(event.target.value.replace(/[^\d.,]/g, ""))}
          inputMode="decimal"
          autoComplete="off"
        />
        {paidCents > 0 && (
          <>
            <Chips legend="¿Cómo se pagó?" options={PAYMENT_METHODS.map((option) => ({ value: option.id, label: option.label }))} value={method} onChange={setMethod} />
            {method === "CASH" && canTakeFromRegister && (
              <label className="flex min-h-11 items-center gap-3 font-semibold">
                <input type="checkbox" checked={fromRegister} onChange={(event) => setFromRegister(event.target.checked)} className="size-5 accent-[var(--sign)]" />
                El efectivo sale del cajón
              </label>
            )}
          </>
        )}
        {owedCents > 0 && (
          <label className="block text-sm font-semibold">
            Pagar hasta
            <input
              type="date"
              value={due}
              min={purchasedOn}
              onChange={(event) => event.target.value && setDueOn(event.target.value)}
              className="mt-1 block h-12 rounded-lg border border-rule-strong bg-shelf-raised px-3 font-normal"
            />
          </label>
        )}
      </section>

      <TextField label="Nota (opcional)" value={note} onChange={(event) => setNote(event.target.value)} maxLength={200} autoComplete="off" />
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        Registrar compra
      </PrimaryButton>
    </form>
  );
}

/** The presentation customers buy most often: the smallest one. Its price is the one the purchase may update. */
function soldPresentation(product: ProductDetail) {
  return [...product.presentations].sort((first, second) => first.factor - second.factor)[0];
}

interface LineEditorProps {
  line: Line;
  recoversTax: boolean;
  canChangePrice: boolean;
  canSeeCosts: boolean;
  onChange: (patch: Partial<Line>) => void;
  onRemove: () => void;
}

function LineEditor({ line, recoversTax, canChangePrice, canSeeCosts, onChange, onRemove }: LineEditorProps) {
  const product = line.product;
  const presentation = product.presentations.find((option) => option.id === line.presentationId) ?? product.presentations[0];
  const sold = soldPresentation(product);
  const quantity = Number(line.quantity.replace(",", "."));
  const totalCents = parseMoney(line.total);
  const baseQuantity = Number.isFinite(quantity) ? Math.round(quantity * presentation.factor) : 0;
  const newUnitCost = totalCents !== null && baseQuantity > 0 ? unitCost(costOf(totalCents, recoversTax), baseQuantity) : null;
  const oldUnitCost = canSeeCosts && product.stock > 0 && product.stockValueCents != null ? (product.stockValueCents * 1000) / product.stock : null;
  const newSoldCost = newUnitCost === null ? null : Math.round((newUnitCost * sold.factor) / 1000);
  const oldSoldCost = oldUnitCost === null ? null : Math.round((oldUnitCost * sold.factor) / 1000);
  const suggestion = newSoldCost !== null && oldSoldCost !== null ? suggestedPrice(sold.priceCents, oldSoldCost, newSoldCost) : null;

  return (
    <div className="space-y-3 rounded-xl border border-rule p-3">
      <div className="flex items-start justify-between gap-2">
        <p className="min-w-0 font-semibold break-words">{product.name}</p>
        <button type="button" onClick={onRemove} aria-label={`Quitar ${product.name}`} className="grid size-11 shrink-0 place-items-center rounded-lg text-ink-soft">
          <Trash2 className="size-4" aria-hidden />
        </button>
      </div>
      {product.presentations.length > 1 && (
        <Chips
          legend="Llegó en"
          options={product.presentations.map((option) => ({ value: option.id, label: option.name }))}
          value={line.presentationId}
          onChange={(presentationId) => onChange({ presentationId })}
        />
      )}
      {product.variants.length > 1 && (
        <Chips
          legend="Variante"
          options={product.variants.map((variant) => ({ value: variant.id, label: variant.name }))}
          value={line.variantId ?? product.variants[0].id}
          onChange={(variantId) => onChange({ variantId })}
        />
      )}
      <div className="grid grid-cols-2 gap-2">
        <TextField
          label={`Cantidad (${presentation.name})`}
          value={line.quantity}
          onChange={(event) => onChange({ quantity: event.target.value.replace(/[^\d.,]/g, "") })}
          inputMode="decimal"
          autoComplete="off"
        />
        <TextField label="Costo total (S/)" value={line.total} onChange={(event) => onChange({ total: event.target.value.replace(/[^\d.,]/g, "") })} inputMode="decimal" autoComplete="off" />
      </div>
      {product.tracking === "LOT" && (
        <div className="grid grid-cols-2 gap-2">
          <TextField label="Lote (opcional)" value={line.lotCode} onChange={(event) => onChange({ lotCode: event.target.value })} maxLength={40} autoComplete="off" />
          <label className="text-sm font-semibold">
            Vence el
            <input
              type="date"
              value={line.expiresOn}
              onChange={(event) => onChange({ expiresOn: event.target.value })}
              className="mt-1 block h-12 w-full rounded-lg border border-rule-strong bg-shelf-raised px-3 font-normal"
            />
          </label>
        </div>
      )}
      {product.tracking === "SERIAL" && (
        <label className="block text-sm font-semibold">
          Números de serie, uno por línea
          <textarea
            value={line.serials}
            onChange={(event) => onChange({ serials: event.target.value })}
            rows={3}
            className="mt-1 block w-full rounded-lg border border-rule-strong bg-shelf-raised px-3 py-2 font-mono font-normal"
          />
        </label>
      )}
      {newSoldCost !== null && (
        <div className="rounded-lg bg-shelf px-3 py-2 text-sm">
          <p>
            Cada {sold.name.toLowerCase()} cuesta ahora <strong className="tabular">{formatMoney(newSoldCost)}</strong> y se vende a{" "}
            <strong className="tabular">{formatMoney(sold.priceCents)}</strong> ({marginLabel(sold.priceCents, newSoldCost)}).
          </p>
          {canChangePrice && (
            <label className="mt-2 flex flex-wrap items-center gap-2 font-semibold">
              <input
                type="checkbox"
                checked={line.acceptPrice}
                onChange={(event) =>
                  onChange({ acceptPrice: event.target.checked, newPrice: line.newPrice || ((suggestion ?? sold.priceCents) / 100).toFixed(2) })
                }
                className="size-5 accent-[var(--sign)]"
              />
              Cambiar precio de {sold.name.toLowerCase()}
              {suggestion !== null && suggestion !== sold.priceCents && <span className="font-normal text-ink-soft">(sugerido {formatMoney(suggestion)})</span>}
            </label>
          )}
          {canChangePrice && line.acceptPrice && (
            <div className="mt-2 max-w-40">
              <TextField
                label="Nuevo precio (S/)"
                value={line.newPrice}
                onChange={(event) => onChange({ newPrice: event.target.value.replace(/[^\d.,]/g, "") })}
                inputMode="decimal"
                autoComplete="off"
              />
            </div>
          )}
        </div>
      )}
    </div>
  );
}

function ProductPicker({ businessId, onPick }: { businessId: string; onPick: (product: ProductDetail) => void }) {
  const [typed, setTyped] = useState("");
  const [found, setFound] = useState<ProductSummary[]>([]);
  const [loading, setLoading] = useState<string | null>(null);
  const text = typed.trim();

  useEffect(() => {
    if (text.length < 2) return;
    let active = true;
    const timer = window.setTimeout(() => {
      api.products(businessId, { search: text }).then(
        (page) => {
          if (active) setFound(page.items.filter((item) => item.kind !== "SERVICE").slice(0, 8));
        },
        () => undefined,
      );
    }, 200);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [businessId, text]);

  return (
    <div>
      <div className="relative">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-5 -translate-y-1/2 text-ink-soft" aria-hidden />
        <input
          type="search"
          value={typed}
          onChange={(event) => {
            setTyped(event.target.value);
            if (event.target.value.trim().length < 2) setFound([]);
          }}
          aria-label="Buscar un producto para agregar a la compra"
          placeholder="Agregar producto"
          autoComplete="off"
          className="h-12 w-full rounded-xl border border-rule bg-well pr-3 pl-10 outline-none focus:border-notebook"
        />
      </div>
      {text.length >= 2 && found.length > 0 && (
        <ul className="mt-1 divide-y divide-rule-soft rounded-lg border border-rule">
          {found.map((item) => (
            <li key={item.id}>
              <button
                type="button"
                disabled={loading !== null}
                onClick={async () => {
                  setLoading(item.id);
                  try {
                    onPick(await api.product(businessId, item.id));
                    setTyped("");
                    setFound([]);
                  } finally {
                    setLoading(null);
                  }
                }}
                className="flex min-h-11 w-full items-center justify-between gap-3 px-3 text-left"
              >
                <span className="text-sm font-semibold">{[item.name, item.brand].filter(Boolean).join(" · ")}</span>
                {loading === item.id ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <Plus className="size-4 text-ink-soft" aria-hidden />}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function SupplierPicker({
  businessId,
  supplier,
  onPick,
}: {
  businessId: string;
  supplier: { id: string; displayName: string } | null;
  onPick: (supplier: { id: string; displayName: string; creditDays: number | null } | null) => void;
}) {
  const [typed, setTyped] = useState("");
  const [found, setFound] = useState<SupplierSummary[]>([]);
  const [creating, setCreating] = useState(false);
  const text = typed.trim();

  useEffect(() => {
    if (supplier) return;
    let active = true;
    const timer = window.setTimeout(() => {
      api.suppliers(businessId, text).then(
        (items) => {
          if (active) setFound(items.slice(0, 6));
        },
        () => undefined,
      );
    }, 180);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [businessId, text, supplier]);

  if (supplier) {
    return (
      <div className="flex items-center justify-between gap-3 rounded-xl border border-rule-strong px-4 py-3">
        <p className="min-w-0">
          <span className="block text-sm text-ink-soft">Proveedor</span>
          <span className="block font-semibold break-words">{supplier.displayName}</span>
        </p>
        <button type="button" onClick={() => onPick(null)} className="h-11 shrink-0 font-semibold underline underline-offset-4">
          Cambiar
        </button>
      </div>
    );
  }
  if (creating) {
    return (
      <div className="rounded-xl border border-rule">
        <p className="px-5 pt-4 font-semibold">Nuevo proveedor</p>
        <SupplierForm businessId={businessId} supplier={null} startName={text} embedded onSaved={onPick} />
        <button type="button" onClick={() => setCreating(false)} className="mb-3 h-11 w-full font-semibold underline underline-offset-4">
          Cancelar
        </button>
      </div>
    );
  }
  return (
    <div>
      <label className="text-sm font-semibold" htmlFor="supplier-search">
        Proveedor (opcional si se paga completa)
      </label>
      <div className="relative mt-1">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-5 -translate-y-1/2 text-ink-soft" aria-hidden />
        <input
          id="supplier-search"
          type="search"
          value={typed}
          onChange={(event) => setTyped(event.target.value)}
          placeholder="Nombre, RUC o celular"
          autoComplete="off"
          className="h-12 w-full rounded-xl border border-rule bg-well pr-3 pl-10 outline-none focus:border-notebook"
        />
      </div>
      <ul className="mt-1 divide-y divide-rule-soft">
        {found.map((item) => (
          <li key={item.id}>
            <button
              type="button"
              onClick={() => onPick({ id: item.id, displayName: item.displayName, creditDays: item.creditDays ?? null })}
              className="flex min-h-11 w-full items-center justify-between gap-3 text-left"
            >
              <span className="text-sm font-semibold">{item.displayName}</span>
              {item.owedCents > 0 && <span className="text-xs text-warn">Le debes {formatMoney(item.owedCents)}</span>}
            </button>
          </li>
        ))}
      </ul>
      <button type="button" onClick={() => setCreating(true)} className="mt-1 h-11 font-semibold text-notebook underline underline-offset-4">
        + Nuevo proveedor
      </button>
    </div>
  );
}
