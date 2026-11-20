"use client";

import { ArrowDown, ArrowUp, ArrowUpDown, Check, ChevronDown } from "lucide-react";
import { useEffect, useRef, useState, type ReactNode } from "react";

export interface Chip<T extends string> {
  value: T;
  label: string;
  count?: number;
  /** Text tone for the count when it needs attention. */
  tone?: string;
}

/** Quick filters for the questions people actually ask ("what is running out?"), each with how many match. */
export function FilterChips<T extends string>({ label, chips, value, onChange }: { label: string; chips: Chip<T>[]; value: T; onChange: (value: T) => void }) {
  return (
    <div role="group" aria-label={label} className="no-scrollbar -mx-1 flex gap-1.5 overflow-x-auto px-1 py-0.5">
      {chips.map((chip) => {
        const selected = chip.value === value;
        return (
          <button
            key={chip.value}
            type="button"
            aria-pressed={selected}
            onClick={() => onChange(chip.value)}
            className={`inline-flex h-8 shrink-0 items-center gap-2 rounded-full border px-3 text-[13px] transition-colors ${
              selected ? "border-ink bg-ink text-counter" : "border-rule bg-shelf-raised text-ink-mid hover:border-rule-strong hover:text-ink"
            }`}
          >
            {chip.label}
            {chip.count !== undefined && (
              <span className={`font-mono text-xs tabular ${selected ? "text-counter/75" : (chip.tone ?? "text-ink-faint")}`}>{chip.count}</span>
            )}
          </button>
        );
      })}
    </div>
  );
}

export type Direction = "ascending" | "descending";

/** A column title that sorts the list. Pressing it again flips the order. */
export function SortHeader({ label, active, direction, onSort, align = "left" }: { label: string; active: boolean; direction: Direction; onSort: () => void; align?: "left" | "right" }) {
  const Icon = !active ? ArrowUpDown : direction === "ascending" ? ArrowUp : ArrowDown;
  return (
    <th scope="col" aria-sort={active ? direction : "none"} className={`px-3 py-2 font-normal ${align === "right" ? "text-right" : "text-left"}`}>
      <button
        type="button"
        onClick={onSort}
        className={`group inline-flex items-center gap-1.5 rounded px-1 -mx-1 text-xs font-medium tracking-wide uppercase transition-colors ${
          active ? "text-ink" : "text-ink-faint hover:text-ink"
        } ${align === "right" ? "flex-row-reverse" : ""}`}
      >
        {label}
        <Icon className={`size-3.5 ${active ? "" : "opacity-0 group-hover:opacity-100 group-focus-visible:opacity-100"}`} aria-hidden />
      </button>
    </th>
  );
}

export function PlainHeader({ children, align = "left" }: { children: ReactNode; align?: "left" | "right" }) {
  return (
    <th scope="col" className={`px-3 py-2 text-xs font-medium tracking-wide text-ink-faint uppercase ${align === "right" ? "text-right" : "text-left"}`}>
      {children}
    </th>
  );
}

/** The same orders as the column titles, for screens where the table becomes a list. */
export function SortMenu<T extends string>({ options, value, onChange }: { options: { value: T; label: string }[]; value: T; onChange: (value: T) => void }) {
  const [open, setOpen] = useState(false);
  const box = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!open) return;
    const close = (event: MouseEvent | KeyboardEvent) => {
      if (event instanceof KeyboardEvent ? event.key === "Escape" : !box.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", close);
    return () => {
      document.removeEventListener("mousedown", close);
      document.removeEventListener("keydown", close);
    };
  }, [open]);
  const current = options.find((option) => option.value === value);
  return (
    <div ref={box} className="relative shrink-0">
      <button
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((shown) => !shown)}
        className="inline-flex h-8 items-center gap-1.5 rounded-full border border-rule bg-shelf-raised px-3 text-[13px] text-ink-mid transition-colors hover:border-rule-strong hover:text-ink"
      >
        <ArrowUpDown className="size-3.5" aria-hidden />
        <span className="sr-only">Ordenar por </span>
        <span className="max-sm:sr-only">{current?.label}</span>
        <ChevronDown className="size-3.5 max-sm:hidden" aria-hidden />
      </button>
      {open && (
        <div role="menu" className="absolute top-full right-0 z-30 mt-1.5 w-56 overflow-hidden rounded-xl bg-shelf-raised py-1 shadow-float">
          {options.map((option) => (
            <button
              key={option.value}
              type="button"
              role="menuitemradio"
              aria-checked={option.value === value}
              onClick={() => {
                onChange(option.value);
                setOpen(false);
              }}
              className="flex h-10 w-full items-center gap-2.5 px-3 text-left text-sm hover:bg-well"
            >
              <Check className={`size-4 ${option.value === value ? "" : "invisible"}`} strokeWidth={2.5} aria-hidden />
              {option.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
