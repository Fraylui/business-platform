"use client";

import { X } from "lucide-react";
import { useId, useState, type KeyboardEvent } from "react";
import { addValues, combinationKey, combinations, COMMON_COLORS, MAX_AXES, MAX_COMBINATIONS, SIZE_RUNS, type Axis, type Combination } from "@/domain/variants";
import { TextField } from "./controls";

interface Props {
  axes: Axis[];
  onAxes: (axes: Axis[]) => void;
  /** Combinations the person switched off, such as a size that never comes in red. */
  off: Set<string>;
  onOff: (off: Set<string>) => void;
  built: Combination[];
  onBarcode: (key: string, barcode: string) => void;
}

/**
 * Sizes and colors typed once, as chips. The grid below shows every combination; a tap switches one off. Nobody
 * writes "M · Negro" by hand.
 */
export function VariantAxes({ axes, onAxes, off, onOff, built, onBarcode }: Props) {
  const all = combinations(axes);
  const change = (index: number, axis: Axis) => onAxes(axes.map((item, position) => (position === index ? axis : item)));
  const toggle = (values: string[]) => {
    const key = combinationKey(values);
    const next = new Set(off);
    if (next.has(key)) next.delete(key);
    else next.add(key);
    onOff(next);
  };
  const [first, second] = axes;

  return (
    <div className="space-y-5">
      {axes.map((axis, index) => (
        <AxisEditor
          key={index}
          axis={axis}
          suggestions={index === 0 ? "sizes" : "colors"}
          onChange={(next) => change(index, next)}
          onRemove={axes.length > 1 ? () => onAxes(axes.filter((_, position) => position !== index)) : undefined}
        />
      ))}
      {axes.length < MAX_AXES && (
        <button
          type="button"
          onClick={() => onAxes([...axes, { name: axes.length === 0 ? "Talla" : "Color", values: [] }])}
          className="h-11 font-semibold text-notebook"
        >
          + Agregar {axes.length === 0 ? "tallas" : "otra característica, como color"}
        </button>
      )}

      {all.length > MAX_COMBINATIONS && (
        <p className="text-sm text-danger">
          Son {all.length} combinaciones. El máximo es {MAX_COMBINATIONS}: quita algunos valores.
        </p>
      )}

      {all.length > 0 && all.length <= MAX_COMBINATIONS && (
        <div className="space-y-3">
          <p className="text-sm text-ink-soft">
            <span className="font-semibold text-ink">{built.length}</span> {built.length === 1 ? "combinación" : "combinaciones"}. Toca una para quitarla si no
            la vendes.
          </p>
          {first && second && first.values.length > 0 && second.values.length > 0 ? (
            <div className="overflow-x-auto rounded-xl border border-rule">
              <table className="w-full min-w-max border-collapse text-sm">
                <thead>
                  <tr className="bg-shelf">
                    <th scope="col" className="sticky left-0 bg-shelf px-3 py-2 text-left text-xs font-medium text-ink-soft">
                      {first.name} \ {second.name}
                    </th>
                    {second.values.map((value) => (
                      <th key={value} scope="col" className="px-2 py-2 text-center text-xs font-semibold">
                        {value}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {first.values.map((row) => (
                    <tr key={row} className="border-t border-rule-soft">
                      <th scope="row" className="sticky left-0 bg-counter px-3 py-1.5 text-left font-semibold">
                        {row}
                      </th>
                      {second.values.map((column) => {
                        const values = [row, column];
                        const on = !off.has(combinationKey(values));
                        return (
                          <td key={column} className="px-1.5 py-1.5 text-center">
                            <button
                              type="button"
                              aria-pressed={on}
                              aria-label={`${row} · ${column}: ${on ? "se vende" : "no se vende"}`}
                              onClick={() => toggle(values)}
                              className={`size-9 rounded-lg border text-base transition-colors ${on ? "border-sign bg-sign-wash text-sign" : "border-dashed border-rule-strong text-ink-faint"}`}
                            >
                              {on ? "✓" : "–"}
                            </button>
                          </td>
                        );
                      })}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : (
            <div className="flex flex-wrap gap-2">
              {all.map((values) => {
                const on = !off.has(combinationKey(values));
                return (
                  <button
                    key={values.join("|")}
                    type="button"
                    aria-pressed={on}
                    onClick={() => toggle(values)}
                    className={`h-9 rounded-full border px-3 text-sm font-semibold ${on ? "border-sign bg-sign-wash text-sign" : "border-dashed border-rule-strong text-ink-faint line-through"}`}
                  >
                    {values.join(" · ")}
                  </button>
                );
              })}
            </div>
          )}
          <Barcodes built={built} onBarcode={onBarcode} />
        </div>
      )}
    </div>
  );
}

function AxisEditor({
  axis,
  suggestions,
  onChange,
  onRemove,
}: {
  axis: Axis;
  suggestions: "sizes" | "colors";
  onChange: (axis: Axis) => void;
  onRemove?: () => void;
}) {
  const [typed, setTyped] = useState("");
  const inputId = useId();
  const commit = () => {
    if (!typed.trim()) return;
    onChange({ ...axis, values: addValues(axis.values, typed) });
    setTyped("");
  };
  const onKey = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === "Enter" || event.key === ",") {
      event.preventDefault();
      commit();
    } else if (event.key === "Backspace" && !typed && axis.values.length > 0) {
      onChange({ ...axis, values: axis.values.slice(0, -1) });
    }
  };
  const missingColors = COMMON_COLORS.filter((color) => !axis.values.some((value) => value.toLocaleLowerCase("es-PE") === color.toLocaleLowerCase("es-PE")));

  return (
    <fieldset className="space-y-2 rounded-xl border border-rule p-3">
      <div className="flex items-end gap-2">
        <div className="w-40">
          <TextField
            label="Característica"
            value={axis.name}
            onChange={(event) => onChange({ ...axis, name: event.target.value.slice(0, 30) })}
            autoComplete="off"
          />
        </div>
        {onRemove && (
          <button type="button" onClick={onRemove} className="ml-auto h-11 px-2 text-sm text-ink-soft hover:text-danger">
            Quitar
          </button>
        )}
      </div>
      <label htmlFor={inputId} className="block text-sm font-semibold">
        Valores
      </label>
      <div className="flex min-h-11 flex-wrap items-center gap-1.5 rounded-lg border border-rule bg-shelf-raised px-2 py-1.5 focus-within:border-sign">
        {axis.values.map((value) => (
          <span key={value} className="inline-flex h-8 items-center gap-1 rounded-md bg-well pr-1 pl-2.5 text-sm font-semibold">
            {value}
            <button
              type="button"
              aria-label={`Quitar ${value}`}
              onClick={() =>
                onChange({
                  ...axis,
                  values: axis.values.filter((item) => item !== value),
                })
              }
              className="grid size-6 place-items-center rounded text-ink-soft hover:text-danger"
            >
              <X className="size-3.5" aria-hidden />
            </button>
          </span>
        ))}
        <input
          id={inputId}
          value={typed}
          onChange={(event) => setTyped(event.target.value)}
          onKeyDown={onKey}
          onBlur={commit}
          placeholder={axis.values.length === 0 ? (suggestions === "sizes" ? "S, M, L…" : "Negro, Blanco…") : ""}
          className="h-8 min-w-24 flex-1 bg-transparent text-base outline-none"
          autoComplete="off"
        />
      </div>
      <p className="text-xs text-ink-soft">Sepáralos con coma o Enter.</p>
      <div className="flex flex-wrap gap-1.5">
        {suggestions === "sizes"
          ? SIZE_RUNS.map((run) => (
              <button
                key={run.label}
                type="button"
                onClick={() =>
                  onChange({
                    ...axis,
                    values: addValues(axis.values, run.values.join(",")),
                  })
                }
                className="h-8 rounded-full border border-rule px-3 text-xs font-semibold hover:border-rule-strong"
              >
                {run.label}
              </button>
            ))
          : missingColors.slice(0, 6).map((color) => (
              <button
                key={color}
                type="button"
                onClick={() => onChange({ ...axis, values: addValues(axis.values, color) })}
                className="h-8 rounded-full border border-rule px-3 text-xs font-semibold hover:border-rule-strong"
              >
                + {color}
              </button>
            ))}
      </div>
    </fieldset>
  );
}

/** Factory barcodes are optional; whatever has none gets one printed with its label. */
function Barcodes({ built, onBarcode }: { built: Combination[]; onBarcode: (key: string, barcode: string) => void }) {
  return (
    <details className="group">
      <summary className="inline-flex h-11 cursor-pointer list-none items-center text-sm font-semibold text-notebook">
        <span className="group-open:hidden">Escribir códigos de barras de fábrica (opcional)</span>
        <span className="hidden group-open:inline">Ocultar códigos</span>
      </summary>
      <div className="grid gap-2 sm:grid-cols-2">
        {built.map((item) => (
          <TextField
            key={item.key}
            label={item.name}
            value={item.barcode}
            onChange={(event) => onBarcode(item.key, event.target.value)}
            maxLength={32}
            autoComplete="off"
          />
        ))}
      </div>
    </details>
  );
}
