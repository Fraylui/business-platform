"use client";

import { FileText, ShieldCheck } from "lucide-react";
import { useMemo, useState } from "react";
import {
  availableStock,
  formatMoney,
  formatQuantity,
  type CatalogItem,
  type Inventory,
  type SaleLine,
  type Selection,
} from "@/domain/sale";
import { Sheet } from "./sheet";

interface OptionSheetProps {
  item: CatalogItem | null;
  catalog: CatalogItem[];
  inventory: Inventory;
  lines: SaleLine[];
  onClose: () => void;
  onConfirm: (item: CatalogItem, selection: Selection) => void;
}

type Step = "option" | "variant" | "serial" | "attendant";

function stepsFor(item: CatalogItem): Step[] {
  const steps: Step[] = [];
  if (item.options && item.options.length > 1) steps.push("option");
  if (item.variants?.length) steps.push("variant");
  if (item.serials?.length) steps.push("serial");
  if (item.attendants && item.attendants.length > 1) steps.push("attendant");
  return steps;
}

const stepTitle: Record<Step, string> = {
  option: "¿Cómo lo lleva?",
  variant: "¿Cuál lleva?",
  serial: "¿Qué unidad entregas?",
  attendant: "¿Quién atiende?",
};

/** Asks only what this item needs, and adds it as soon as the last answer is tapped. */
export function OptionSheet({ item, catalog, inventory, lines, onClose, onConfirm }: OptionSheetProps) {
  return (
    <Sheet open={item !== null} title={item?.name ?? "Elegir opción"} onClose={onClose}>
      {item && (
        <OptionSteps
          key={item.id}
          item={item}
          catalog={catalog}
          inventory={inventory}
          lines={lines}
          onConfirm={onConfirm}
        />
      )}
    </Sheet>
  );
}

function OptionSteps({ item, catalog, inventory, lines, onConfirm }: Omit<OptionSheetProps, "item" | "onClose"> & { item: CatalogItem }) {
  const steps = useMemo(() => stepsFor(item), [item]);
  const [stepIndex, setStepIndex] = useState(0);
  const [selection, setSelection] = useState<Selection>({
    optionId: item.options?.length === 1 ? item.options[0].id : undefined,
    attendantId: item.attendants?.length === 1 ? item.attendants[0].id : undefined,
  });

  const step = steps[stepIndex];

  const answer = (patch: Selection) => {
    const next = { ...selection, ...patch };
    if (stepIndex === steps.length - 1) {
      onConfirm(item, next);
      return;
    }
    setSelection(next);
    setStepIndex(stepIndex + 1);
  };

  const rowClass =
    "flex min-h-16 w-full items-center justify-between gap-4 px-5 py-3 text-left transition-colors hover:bg-shelf-raised active:bg-well disabled:opacity-45";

  return (
    <div className="pb-4">
      {(item.requiresPrescription || item.warrantyMonths) && (
        <div className="space-y-1 px-5 pt-3 text-sm">
          {item.requiresPrescription && (
            <p className="flex items-center gap-2 rounded-lg bg-notebook-wash px-3 py-2 font-semibold text-notebook">
              <FileText className="size-4 shrink-0" aria-hidden />
              Pide la receta médica antes de vender.
            </p>
          )}
          {item.warrantyMonths && (
            <p className="flex items-center gap-2 text-ink-soft">
              <ShieldCheck className="size-4 shrink-0" aria-hidden />
              Garantía de {item.warrantyMonths} {item.warrantyMonths === 1 ? "mes" : "meses"}
            </p>
          )}
        </div>
      )}

      <p className="px-5 pt-4 pb-1 font-display text-2xl font-extrabold text-ink-mid uppercase">
        {step === "variant" && item.variantLabel ? `${item.variantLabel}` : stepTitle[step]}
      </p>

      <ul className="divide-y divide-rule-soft">
        {step === "option" &&
          item.options?.map((option) => {
            const free = availableStock(item, selection, lines, inventory, catalog);
            const blocked = free < option.factor;
            return (
              <li key={option.id}>
                <button type="button" className={rowClass} disabled={blocked} onClick={() => answer({ optionId: option.id })}>
                  <span className="text-lg font-semibold">
                    {option.label}
                    {blocked && <span className="ml-2 text-sm font-normal text-danger">No alcanza el stock</span>}
                  </span>
                  <span className="font-display text-3xl font-black tabular">{formatMoney(option.priceCents)}</span>
                </button>
              </li>
            );
          })}

        {step === "variant" &&
          item.variants?.map((variant) => {
            const free = availableStock(item, { ...selection, variantId: variant.id }, lines, inventory, catalog);
            return (
              <li key={variant.id}>
                <button type="button" className={rowClass} disabled={free <= 0} onClick={() => answer({ variantId: variant.id })}>
                  <span className="font-display text-4xl leading-none font-black">{variant.label}</span>
                  <span className={`text-sm font-semibold ${free <= 0 ? "text-danger" : "text-ink-soft"}`}>
                    {free <= 0 ? "Agotado" : `Hay ${formatQuantity(free)}`}
                  </span>
                </button>
              </li>
            );
          })}

        {step === "serial" &&
          (inventory.serials[item.id] ?? []).map((serial) => {
            const taken = lines.some((line) => line.selection.serial === serial);
            return (
              <li key={serial}>
                <button type="button" className={rowClass} disabled={taken} onClick={() => answer({ serial })}>
                  <span className="font-mono text-lg font-medium">{serial}</span>
                  <span className="text-sm text-ink-soft">{taken ? "Ya está en la venta" : formatMoney(item.priceCents)}</span>
                </button>
              </li>
            );
          })}

        {step === "attendant" &&
          item.attendants?.map((attendant) => (
            <li key={attendant.id}>
              <button type="button" className={rowClass} onClick={() => answer({ attendantId: attendant.id })}>
                <span className="text-lg font-semibold">{attendant.name}</span>
                <span className="font-display text-3xl font-black tabular">{formatMoney(item.priceCents)}</span>
              </button>
            </li>
          ))}
      </ul>
    </div>
  );
}
