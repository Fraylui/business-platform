"use client";

import { useId, type InputHTMLAttributes, type ReactNode } from "react";

export const controlClass =
  "h-12 w-full rounded-lg border border-rule-strong bg-shelf-raised px-3 text-base text-ink outline-none transition-colors placeholder:text-ink-faint focus:border-ink aria-invalid:border-danger disabled:opacity-60";

interface TextFieldProps extends InputHTMLAttributes<HTMLInputElement> {
  label: string;
  hint?: ReactNode;
  error?: string;
}

export function TextField({ label, hint, error, ...input }: TextFieldProps) {
  const id = useId();
  const note = error ?? hint;
  return (
    <div className="min-w-0">
      <label htmlFor={id} className="block text-sm font-semibold text-ink">
        {label}
      </label>
      <input id={id} aria-invalid={Boolean(error)} aria-describedby={note ? `${id}-note` : undefined} className={`mt-1 ${controlClass}`} {...input} />
      {note && (
        <p id={`${id}-note`} className={`mt-1 text-sm ${error ? "font-semibold text-danger" : "text-ink-soft"}`}>
          {note}
        </p>
      )}
    </div>
  );
}

interface ChipsProps<T extends string> {
  legend: string;
  options: { value: T; label: string; disabled?: boolean }[];
  value: T;
  onChange: (value: T) => void;
}

export function Chips<T extends string>({ legend, options, value, onChange }: ChipsProps<T>) {
  return (
    <fieldset>
      <legend className="text-sm font-semibold text-ink">{legend}</legend>
      <div className="mt-1.5 flex flex-wrap gap-2">
        {options.map((option) => (
          <button
            key={option.value}
            type="button"
            aria-pressed={value === option.value}
            disabled={option.disabled}
            onClick={() => onChange(option.value)}
            className={`min-h-11 rounded-lg border px-3 text-[0.9375rem] font-semibold transition-colors disabled:opacity-45 ${
              value === option.value ? "border-ink bg-ink text-counter" : "border-rule-strong text-ink hover:border-ink"
            }`}
          >
            {option.label}
          </button>
        ))}
      </div>
    </fieldset>
  );
}

export function PrimaryButton({ busy, busyLabel, children }: { busy: boolean; busyLabel: string; children: ReactNode }) {
  return (
    <button
      type="submit"
      disabled={busy}
      className="h-14 w-full rounded-xl bg-sign font-display text-2xl font-black tracking-wide text-on-sign uppercase transition-colors hover:bg-sign-pressed disabled:opacity-60"
    >
      {busy ? busyLabel : children}
    </button>
  );
}

export function FormProblem({ message }: { message: string | null }) {
  if (!message) return null;
  return (
    <p role="alert" className="rounded-lg bg-danger/10 px-3 py-2.5 text-sm font-semibold text-danger">
      {message}
    </p>
  );
}
