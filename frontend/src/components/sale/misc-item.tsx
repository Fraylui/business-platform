"use client";

import { Minus, Plus } from "lucide-react";
import { useState } from "react";
import { isSellableMisc, MISC_NAME_MAX, ONE } from "@/domain/counter";
import { formatMoney, parseMoney } from "@/domain/money";
import { Sheet } from "../sheet";

interface MiscItemProps {
  open: boolean;
  /** What the person searched, so it does not have to be typed again. */
  suggestedName: string;
  onClose: () => void;
  onAdd: (name: string, priceCents: number, quantity: number) => void;
}

/** Sells something that is not registered yet. It stays in a list so the owner can register it later. */
export function MiscItem({ open, suggestedName, onClose, onAdd }: MiscItemProps) {
  return (
    <Sheet open={open} title="Producto varios" onClose={onClose}>
      {open && <MiscItemForm key={suggestedName} suggestedName={suggestedName} onAdd={onAdd} />}
    </Sheet>
  );
}

function MiscItemForm({ suggestedName, onAdd }: { suggestedName: string; onAdd: MiscItemProps["onAdd"] }) {
  const [name, setName] = useState(suggestedName.trim());
  const [price, setPrice] = useState("");
  const [units, setUnits] = useState(1);
  const priceCents = price ? parseMoney(price) : null;
  const ready = isSellableMisc(name, priceCents);

  return (
    <form
      className="px-5 py-4"
      onSubmit={(event) => {
        event.preventDefault();
        if (ready && priceCents !== null) onAdd(name, priceCents, units * ONE);
      }}
    >
      <p className="text-sm text-ink-soft">No toca el stock. Quedará en la lista “Por registrar” de Productos.</p>

      <label htmlFor="misc-name" className="mt-4 block font-semibold">
        ¿Qué vendes?
      </label>
      <input
        id="misc-name"
        autoFocus={!suggestedName.trim()}
        value={name}
        maxLength={MISC_NAME_MAX}
        onChange={(event) => setName(event.target.value)}
        autoComplete="off"
        placeholder="Ej.: Pelota chica"
        className="mt-2 h-14 w-full rounded-xl border border-rule bg-well px-4 text-lg outline-none focus:border-notebook"
      />

      <div className="mt-4 flex flex-wrap items-end gap-4">
        <div className="min-w-36 flex-1">
          <label htmlFor="misc-price" className="block font-semibold">
            Precio por unidad
          </label>
          <input
            id="misc-price"
            autoFocus={Boolean(suggestedName.trim())}
            value={price}
            onChange={(event) => setPrice(event.target.value.replace(/[^\d.,]/g, ""))}
            inputMode="decimal"
            autoComplete="off"
            placeholder="0.00"
            className="mt-2 h-14 w-full rounded-xl border border-rule bg-well px-4 font-mono text-xl outline-none focus:border-notebook"
          />
        </div>
        <div>
          <span className="block font-semibold" id="misc-units-label">
            Cantidad
          </span>
          <span className="mt-2 flex h-14 items-center rounded-xl border border-rule" role="group" aria-labelledby="misc-units-label">
            <button
              type="button"
              onClick={() => setUnits(Math.max(1, units - 1))}
              disabled={units <= 1}
              aria-label="Una unidad menos"
              className="grid size-14 place-items-center rounded-l-xl disabled:opacity-30"
            >
              <Minus className="size-5" aria-hidden />
            </button>
            <span className="min-w-10 text-center font-mono text-lg font-semibold tabular" aria-live="polite">
              {units}
            </span>
            <button type="button" onClick={() => setUnits(Math.min(999, units + 1))} aria-label="Una unidad más" className="grid size-14 place-items-center rounded-r-xl">
              <Plus className="size-5" aria-hidden />
            </button>
          </span>
        </div>
      </div>

      <button
        type="submit"
        disabled={!ready}
        className="mt-5 flex h-14 w-full items-center justify-center gap-2 rounded-xl bg-ink font-semibold text-counter disabled:opacity-35"
      >
        Agregar{ready && priceCents !== null ? ` · ${formatMoney(priceCents * units)}` : ""}
      </button>
    </form>
  );
}
