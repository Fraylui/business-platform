"use client";

import { FileText, ShieldCheck } from "lucide-react";
import { useState } from "react";
import { formatQuantity, ONE, quantityForAmount, type LineChoice } from "@/domain/counter";
import { formatMoney, parseMoney } from "@/domain/money";
import type { SaleItem } from "@/lib/api";
import { Sheet } from "../sheet";

interface ItemChooserProps {
  item: SaleItem | null;
  presentationId?: string;
  takenSerials: string[];
  onClose: () => void;
  onConfirm: (item: SaleItem, choice: LineChoice) => void;
}

const QUICK_AMOUNTS = [250, 500, 1000, 2000];

export function ItemChooser({ item, presentationId, takenSerials, onClose, onConfirm }: ItemChooserProps) {
  return (
    <Sheet open={item !== null} title={item?.name ?? "Elegir"} onClose={onClose}>
      {item && <ChooserBody key={item.id} item={item} presentationId={presentationId} takenSerials={takenSerials} onConfirm={onConfirm} />}
    </Sheet>
  );
}

function Question({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <fieldset className="mt-4">
      <legend className="font-display text-xl font-extrabold tracking-wide text-ink-mid uppercase">{title}</legend>
      <div className="mt-1.5 flex flex-wrap gap-2">{children}</div>
    </fieldset>
  );
}

function Option({ selected, disabled, onClick, children }: { selected: boolean; disabled?: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button
      type="button"
      aria-pressed={selected}
      disabled={disabled}
      onClick={onClick}
      className={`min-h-13 rounded-xl border px-4 py-2 text-left font-semibold transition-colors disabled:opacity-40 ${
        selected ? "border-ink bg-ink text-counter" : "border-rule bg-shelf-raised shadow-lift hover:border-rule-strong"
      }`}
    >
      {children}
    </button>
  );
}

function ChooserBody({ item, presentationId, takenSerials, onConfirm }: Omit<ItemChooserProps, "item" | "onClose"> & { item: SaleItem }) {
  const [presentation, setPresentation] = useState(presentationId ?? item.presentations[0].id);
  const [variant, setVariant] = useState(item.variants.length === 1 ? item.variants[0].id : "");
  const [serial, setSerial] = useState("");
  const [quantity, setQuantity] = useState(ONE);
  const [amount, setAmount] = useState("");
  const [prescription, setPrescription] = useState(false);

  const chosen = item.presentations.find((option) => option.id === presentation) ?? item.presentations[0];
  const serials = (item.variants.find((option) => option.id === variant)?.serials ?? []).filter((option) => !takenSerials.includes(option));
  const measured = item.unit !== "UNIT";
  const amountCents = parseMoney(amount);
  const finalQuantity = measured && amountCents ? quantityForAmount(amountCents, chosen.priceCents) : quantity;
  const ready = Boolean(variant) && (item.tracking !== "SERIAL" || serial) && (!item.requiresPrescription || prescription) && finalQuantity > 0;
  const total = Math.round((chosen.priceCents * finalQuantity) / ONE);

  return (
    <form
      className="px-5 pt-1 pb-5"
      onSubmit={(event) => {
        event.preventDefault();
        if (!ready) return;
        onConfirm(item, {
          presentationId: presentation,
          variantId: variant,
          serial: serial || undefined,
          quantity: finalQuantity,
          prescriptionVerified: prescription,
        });
      }}
    >
      {item.warrantyMonths > 0 && (
        <p className="mt-3 flex items-center gap-2 text-sm text-ink-soft">
          <ShieldCheck className="size-4 shrink-0" aria-hidden />
          Garantía de {item.warrantyMonths} {item.warrantyMonths === 1 ? "mes" : "meses"}
        </p>
      )}

      {item.presentations.length > 1 && (
        <Question title="¿Cómo lo lleva?">
          {item.presentations.map((option) => (
            <Option key={option.id} selected={presentation === option.id} onClick={() => setPresentation(option.id)}>
              {option.name} · <span className="tabular">{formatMoney(option.priceCents)}</span>
            </Option>
          ))}
        </Question>
      )}

      {item.variants.length > 1 && (
        <Question title="¿Cuál lleva?">
          {item.variants.map((option) => (
            <Option
              key={option.id}
              selected={variant === option.id}
              disabled={item.tracking !== "NONE" && option.available <= 0}
              onClick={() => {
                setVariant(option.id);
                setSerial("");
              }}
            >
              {option.name}
              <span className="block text-xs font-normal opacity-80">{option.available > 0 ? `Quedan ${formatQuantity(option.available, item.unit)}` : "Sin stock"}</span>
            </Option>
          ))}
        </Question>
      )}

      {item.tracking === "SERIAL" && variant && (
        <Question title="¿Qué unidad entregas?">
          {serials.length === 0 && <p className="text-ink-soft">No quedan unidades de esta opción.</p>}
          {serials.map((option) => (
            <Option key={option} selected={serial === option} onClick={() => setSerial(option)}>
              <span className="font-mono">{option}</span>
            </Option>
          ))}
        </Question>
      )}

      {measured && (
        <Question title="¿Cuánto lleva?">
          {QUICK_AMOUNTS.map((option) => (
            <Option
              key={option}
              selected={!amount && quantity === option}
              onClick={() => {
                setQuantity(option);
                setAmount("");
              }}
            >
              {formatQuantity(option, item.unit)}
            </Option>
          ))}
          <label className="w-full text-sm font-semibold text-ink-mid">
            O por monto, en soles
            <input
              value={amount}
              onChange={(event) => setAmount(event.target.value.replace(/[^\d.,]/g, ""))}
              inputMode="decimal"
              autoComplete="off"
              placeholder="Ejemplo: 2.00"
              className="mt-1 h-13 w-full rounded-xl border border-rule bg-well px-4 font-mono text-lg outline-none placeholder:font-sans placeholder:text-ink-soft focus:border-notebook"
            />
          </label>
        </Question>
      )}

      {item.requiresPrescription && (
        <label className="mt-4 flex min-h-13 items-center gap-3 rounded-xl bg-notebook-wash px-4 py-3 font-semibold text-notebook">
          <input type="checkbox" checked={prescription} onChange={(event) => setPrescription(event.target.checked)} className="size-5 shrink-0 accent-[var(--notebook)]" />
          <FileText className="size-4 shrink-0" aria-hidden />
          Revisé la receta médica
        </label>
      )}

      <button
        type="submit"
        disabled={!ready}
        className="mt-5 flex h-15 w-full items-center justify-between gap-3 rounded-xl bg-ink px-5 font-bold text-counter transition-opacity disabled:opacity-35"
      >
        <span>Agregar a la venta</span>
        <span className="font-display text-3xl font-black whitespace-nowrap tabular">{formatMoney(total)}</span>
      </button>
    </form>
  );
}
