"use client";

import { Check, LoaderCircle, Monitor, Moon, Sun } from "lucide-react";
import type { CSSProperties } from "react";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { applyAccent, applyTheme, readTheme, type ThemeChoice } from "@/components/shell/theme";
import { ACCENT_ORDER, ACCENTS, type BrandAccent } from "@/domain/appearance";
import { api, errorMessage } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";

const THEMES = [
  { value: "light", label: "Claro", icon: Sun },
  { value: "dark", label: "Oscuro", icon: Moon },
  { value: "system", label: "Automático", icon: Monitor },
] as const;

export function SettingsScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Settings key={business.id} businessId={business.id} tradeName={business.tradeName} />}
    </div>
  );
}

function Settings({ businessId, tradeName }: { businessId: string; tradeName: string }) {
  const [accent, setAccent] = useState<BrandAccent | null>(null);
  const [canChange, setCanChange] = useState(false);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [theme, setTheme] = useState<ThemeChoice>(readTheme);

  useEffect(() => {
    let active = true;
    Promise.all([api.appearance(businessId), api.access(businessId)]).then(
      ([appearance, access]) => {
        if (!active) return;
        setAccent(appearance.accent);
        setCanChange(access.owner || "BUSINESS_CONFIGURE" in access.permissions);
      },
      (reason: unknown) => {
        if (active) setProblem(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const choose = async (next: BrandAccent) => {
    if (!canChange || next === accent || saving) return;
    const previous = accent;
    setAccent(next);
    applyAccent(next);
    setSaving(true);
    setSaved(false);
    setProblem(null);
    try {
      await api.changeAppearance(businessId, next);
      setSaved(true);
    } catch (reason) {
      setProblem(errorMessage(reason));
      if (previous) {
        setAccent(previous);
        applyAccent(previous);
      }
    } finally {
      setSaving(false);
    }
  };

  const chooseTheme = (choice: ThemeChoice) => {
    setTheme(choice);
    applyTheme(choice);
  };

  return (
    <main className="mx-auto w-full max-w-4xl px-4 py-8 sm:px-10 sm:py-12">
      <header className="border-b border-rule pb-6">
        <p className="font-mono text-[11px] tracking-[0.12em] text-ink-faint uppercase">Negocio</p>
        <h1 className="mt-1 font-display text-[1.75rem] leading-tight font-semibold sm:text-[2rem]">Ajustes</h1>
        <p className="mt-1 text-ink-soft">Cómo se ve {tradeName} en cada pantalla de tu equipo.</p>
      </header>

      <section aria-labelledby="accent-title" className="grid gap-6 border-b border-rule py-8 md:grid-cols-[minmax(0,15rem)_minmax(0,1fr)] md:gap-10">
        <div>
          <h2 id="accent-title" className="font-display text-base font-semibold">
            Color del negocio
          </h2>
          <p className="mt-1.5 text-sm leading-relaxed text-ink-soft">Va en el botón de cobrar y en lo que está elegido. Todos se leen bien de día y de noche.</p>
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
          {!canChange && accent !== null && <p className="mt-2 text-sm text-ink-soft">Solo quien configura el negocio puede cambiarlo.</p>}
        </div>

        <div className="min-w-0">
          {accent === null && !problem ? (
            <LoaderCircle className="size-6 animate-spin text-ink-soft" aria-label="Cargando" />
          ) : (
            <div role="radiogroup" aria-labelledby="accent-title" className="flex flex-wrap gap-x-2 gap-y-2.5">
              {ACCENT_ORDER.map((code) => {
                const tone = ACCENTS[code];
                const selected = code === accent;
                return (
                  <button
                    key={code}
                    type="button"
                    role="radio"
                    aria-checked={selected}
                    aria-label={tone.label}
                    disabled={!canChange}
                    onClick={() => void choose(code)}
                    style={{ "--swatch": `oklch(0.56 ${tone.chroma} ${tone.hue})` } as CSSProperties}
                    className={`price-tag flex h-10 items-center gap-1.5 bg-[var(--swatch)] py-0 pr-3.5 pl-8 font-mono text-[11.5px] font-medium tracking-[0.06em] text-white uppercase transition-[transform,opacity,filter] duration-150 disabled:cursor-not-allowed ${
                      selected ? "-translate-y-1 [filter:drop-shadow(0_6px_8px_rgb(0_0_0/0.22))]" : "opacity-75 hover:-translate-y-0.5 hover:opacity-100 disabled:hover:translate-y-0"
                    }`}
                  >
                    {selected && <Check className="size-3.5" strokeWidth={2.5} aria-hidden />}
                    {tone.label}
                  </button>
                );
              })}
            </div>
          )}

          <figure className="mt-7 grid items-end gap-4 rounded-xl bg-well p-4 sm:grid-cols-[minmax(0,1fr)_auto] sm:p-5" aria-label="Vista previa">
            <div className="torn-paper paper-shadow max-w-72 px-4 pt-4 pb-5 font-mono text-[12px]">
              <p className="flex justify-between text-[10.5px] tracking-[0.1em] text-paper-ink-soft uppercase">
                <span>{tradeName.slice(0, 18)}</span>
                <span>Venta</span>
              </p>
              <p className="mt-2.5 flex justify-between">
                <span>Arroz 5 kg</span>
                <span className="tabular">24.50</span>
              </p>
              <p className="flex justify-between">
                <span>Leche x 2</span>
                <span className="tabular">9.00</span>
              </p>
              <span className="dashed-rule mt-2.5 block" aria-hidden />
              <p className="mt-2 flex justify-between text-[14px] font-semibold">
                <span>Total</span>
                <span className="tabular">S/ 33.50</span>
              </p>
            </div>
            <div className="flex flex-col items-start gap-2.5 sm:items-end">
              <span className="inline-flex h-8 items-center rounded-md bg-sign-wash px-3 text-sm font-medium text-sign">Yape elegido</span>
              <span className="inline-flex h-12 items-center rounded-xl bg-sign px-5 text-[15px] font-semibold text-on-sign shadow-lift">Cobrar S/ 33.50</span>
            </div>
            <figcaption className="sr-only">Así se ven el ticket y el botón de cobrar con el color elegido.</figcaption>
          </figure>
          <FormProblem message={problem} />
        </div>
      </section>

      <section aria-labelledby="theme-title" className="grid gap-6 py-8 md:grid-cols-[minmax(0,15rem)_minmax(0,1fr)] md:gap-10">
        <div>
          <h2 id="theme-title" className="font-display text-base font-semibold">
            Tema en este equipo
          </h2>
          <p className="mt-1.5 text-sm leading-relaxed text-ink-soft">Cada persona elige el suyo. Se recuerda en este celular o computadora.</p>
        </div>
        <div role="radiogroup" aria-labelledby="theme-title" className="grid max-w-md grid-cols-3 gap-2 self-start">
          {THEMES.map((option) => {
            const Icon = option.icon;
            const selected = theme === option.value;
            return (
              <button
                key={option.value}
                type="button"
                role="radio"
                aria-checked={selected}
                onClick={() => chooseTheme(option.value)}
                className={`flex h-20 flex-col items-start justify-between rounded-lg border p-3 text-left text-sm transition-colors ${
                  selected ? "border-ink bg-shelf-raised font-medium text-ink" : "border-rule text-ink-mid hover:border-rule-strong hover:text-ink"
                }`}
              >
                <Icon className="size-4" strokeWidth={1.75} aria-hidden />
                {option.label}
              </button>
            );
          })}
        </div>
      </section>
    </main>
  );
}
