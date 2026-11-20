"use client";

import { Check, LoaderCircle } from "lucide-react";
import { useId, type ReactNode } from "react";

/**
 * One setting of the business: what it is and why it matters on the left, the controls on the right. On a phone the
 * explanation sits above. Every settings screen is built from these, so they all read the same way.
 */
export function SettingsBlock({ title, note, aside, children }: { title: string; note: ReactNode; aside?: ReactNode; children: ReactNode }) {
  const id = useId();
  return (
    <section aria-labelledby={id} className="grid gap-5 border-b border-rule py-8 last:border-b-0 md:grid-cols-[minmax(0,15rem)_minmax(0,1fr)] md:gap-10">
      <div>
        <h2 id={id} className="font-display text-base font-semibold">
          {title}
        </h2>
        <p className="mt-1.5 text-sm leading-relaxed text-ink-soft">{note}</p>
        {aside}
      </div>
      <div className="min-w-0">{children}</div>
    </section>
  );
}

/** Says, without moving anything around, that a change is being saved or was saved for everyone. */
export function SaveStatus({ saving, saved }: { saving: boolean; saved: boolean }) {
  return (
    <p aria-live="polite" className="mt-3 flex h-5 items-center gap-1.5 text-sm text-ink-soft">
      {saving && (
        <>
          <LoaderCircle className="size-4 animate-spin" aria-hidden />
          Guardando…
        </>
      )}
      {saved && !saving && (
        <>
          <Check className="size-4 text-stamp" aria-hidden />
          Guardado para todos
        </>
      )}
    </p>
  );
}

/** An on or off setting. On is ink, never the business accent, so a screen full of settings stays calm. */
export function Switch({ label, detail, checked, disabled, onChange }: { label: string; detail?: string; checked: boolean; disabled?: boolean; onChange: (next: boolean) => void }) {
  return (
    <label className={`flex items-center justify-between gap-4 py-3 ${disabled ? "opacity-60" : "cursor-pointer"}`}>
      <span className="min-w-0">
        <span className="block text-sm font-medium">{label}</span>
        {detail && <span className="block text-[13px] text-ink-soft">{detail}</span>}
      </span>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        aria-label={label}
        disabled={disabled}
        onClick={() => onChange(!checked)}
        className={`relative h-6 w-10 shrink-0 rounded-full transition-colors duration-150 disabled:cursor-not-allowed ${checked ? "bg-ink" : "bg-well ring-1 ring-rule ring-inset"}`}
      >
        <span aria-hidden className={`absolute top-0.5 left-0.5 size-5 rounded-full bg-counter shadow-lift transition-transform duration-150 ${checked ? "translate-x-4" : ""}`} />
      </button>
    </label>
  );
}
