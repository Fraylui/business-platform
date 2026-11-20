"use client";

import { Eye, EyeOff, LoaderCircle } from "lucide-react";
import { useId, useState, type InputHTMLAttributes, type ReactNode } from "react";

const inputClass =
  "h-13 w-full rounded-lg border border-(--field-rule) bg-(--field-well)/45 px-3.5 text-[1.0625rem] text-(--field-ink) outline-none transition-colors placeholder:text-(--field-soft) focus:border-(--field-focus) focus:bg-(--field-focus-bg) aria-invalid:border-danger";

interface FieldProps extends InputHTMLAttributes<HTMLInputElement> {
  label: string;
  hint?: ReactNode;
  error?: string;
}

export function Field({ label, hint, error, ...input }: FieldProps) {
  const id = useId();
  const describedBy = error || hint ? `${id}-note` : undefined;
  return (
    <div>
      <label htmlFor={id} className="block text-sm font-semibold text-(--field-ink)">
        {label}
      </label>
      <input id={id} aria-invalid={Boolean(error)} aria-describedby={describedBy} className={`mt-1 ${inputClass}`} {...input} />
      {(error || hint) && (
        <p id={describedBy} className={`mt-1 text-sm ${error ? "font-semibold text-danger" : "text-(--field-soft)"}`}>
          {error ?? hint}
        </p>
      )}
    </div>
  );
}

export function PhoneField({ label = "Celular", error, value, onChange }: { label?: string; error?: string; value: string; onChange: (value: string) => void }) {
  const id = useId();
  return (
    <div>
      <label htmlFor={id} className="block text-sm font-semibold text-(--field-ink)">
        {label}
      </label>
      <div className="relative mt-1">
        <span className="pointer-events-none absolute top-1/2 left-3.5 -translate-y-1/2 font-mono text-(--field-soft)">+51</span>
        <input
          id={id}
          value={value}
          onChange={(event) => onChange(event.target.value.replace(/\D/g, "").slice(0, 9))}
          inputMode="numeric"
          autoComplete="tel-national"
          placeholder="9 dígitos"
          aria-invalid={Boolean(error)}
          aria-describedby={error ? `${id}-error` : undefined}
          className={`${inputClass} pl-13 font-mono`}
        />
      </div>
      {error && (
        <p id={`${id}-error`} className="mt-1 text-sm font-semibold text-danger">
          {error}
        </p>
      )}
    </div>
  );
}

interface PasswordFieldProps {
  label: string;
  value: string;
  onChange: (value: string) => void;
  autoComplete: "current-password" | "new-password";
  hint?: string;
  error?: string;
}

export function PasswordField({ label, value, onChange, autoComplete, hint, error }: PasswordFieldProps) {
  const id = useId();
  const [visible, setVisible] = useState(false);
  const note = error ?? hint;
  return (
    <div>
      <label htmlFor={id} className="block text-sm font-semibold text-(--field-ink)">
        {label}
      </label>
      <div className="relative mt-1">
        <input
          id={id}
          value={value}
          onChange={(event) => onChange(event.target.value)}
          type={visible ? "text" : "password"}
          autoComplete={autoComplete}
          aria-invalid={Boolean(error)}
          aria-describedby={note ? `${id}-note` : undefined}
          className={`${inputClass} pr-12`}
        />
        <button
          type="button"
          onClick={() => setVisible(!visible)}
          aria-label={visible ? "Ocultar contraseña" : "Mostrar contraseña"}
          aria-pressed={visible}
          className="absolute top-1/2 right-1 grid size-11 -translate-y-1/2 place-items-center rounded-lg text-(--field-soft) hover:text-(--field-ink)"
        >
          {visible ? <EyeOff className="size-5" aria-hidden /> : <Eye className="size-5" aria-hidden />}
        </button>
      </div>
      {note && (
        <p id={`${id}-note`} className={`mt-1 text-sm ${error ? "font-semibold text-danger" : "text-(--field-soft)"}`}>
          {note}
        </p>
      )}
    </div>
  );
}

export function SubmitButton({ busy, busyLabel, fit = false, children }: { busy: boolean; busyLabel: string; fit?: boolean; children: ReactNode }) {
  return (
    <button
      type="submit"
      disabled={busy}
      className={`flex items-center justify-center gap-2 rounded-xl bg-sign font-display font-semibold text-on-sign shadow-lift transition-colors hover:bg-sign-pressed disabled:opacity-70 ${
        fit ? "h-11 w-fit px-5 text-base" : "h-13 w-full text-lg"
      }`}
    >
      {busy && <LoaderCircle className="size-5 animate-spin" aria-hidden />}
      {busy ? busyLabel : children}
    </button>
  );
}

export function FormError({ message }: { message: string | null }) {
  return (
    <p role="alert" className={message ? "rounded-lg bg-danger/10 px-3 py-2.5 text-sm font-semibold text-danger" : "hidden"}>
      {message}
    </p>
  );
}
