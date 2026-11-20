"use client";

import { ArrowRight, Check, ChevronDown, X } from "lucide-react";
import Link from "next/link";
import { useEffect, useState, type ReactNode } from "react";
import { api, errorMessage, type SetupView } from "@/lib/api";
import { FormProblem } from "@/components/inventory/controls";

interface Step {
  done: boolean;
  title: string;
  detail: string;
  href: string;
  action: string;
  shortcut?: ReactNode;
}

/** Whether this very device already receives alerts; each phone or computer is subscribed on its own. */
function useDeviceAlerts(): boolean {
  const [on, setOn] = useState(false);
  useEffect(() => {
    if (!("serviceWorker" in navigator)) return;
    let active = true;
    navigator.serviceWorker
      .getRegistration("/sw.js")
      .then((registration) => registration?.pushManager?.getSubscription())
      .then(
        (subscription) => active && setOn(Boolean(subscription)),
        () => undefined,
      );
    return () => {
      active = false;
    };
  }, []);
  return on;
}

/**
 * The five steps that leave a new business ready, at the top of the owner's home. Each one is marked when the business
 * really does it, and the list leaves by itself once everything is done.
 */
export function SetupList({ businessId, initial }: { businessId: string; initial: SetupView }) {
  const [setup, setSetup] = useState(initial);
  const [problem, setProblem] = useState<string | null>(null);
  const [expanded, setExpanded] = useState(false);
  const alerts = useDeviceAlerts();

  const change = async (request: Parameters<typeof api.changeSetup>[1]) => {
    setProblem(null);
    try {
      setSetup(await api.changeSetup(businessId, request));
    } catch (reason) {
      setProblem(errorMessage(reason));
    }
  };

  const steps: Step[] = [
    { done: setup.products, title: "Tus productos", detail: "Agrega lo que vendes con su stock, uno por uno o todos desde Excel.", href: "/productos", action: "Agregar productos" },
    { done: setup.firstSale, title: "Tu primera venta", detail: "Cobra una venta en el mostrador; el ticket sale al instante.", href: "/", action: "Cobrar mi primera venta" },
    {
      done: setup.cash,
      title: "Cómo manejas el dinero",
      detail: "Elige si solo anotas lo que entra, o si abres y cuadras una caja por turno.",
      href: "/caja",
      action: "Elegir en Caja",
      shortcut: (
        <button type="button" onClick={() => void change({ cashConfirmed: true })} className="text-sm font-medium text-ink-mid underline-offset-4 hover:text-ink hover:underline">
          Solo anoto lo que entra
        </button>
      ),
    },
    {
      done: setup.team,
      title: "Tu equipo",
      detail: "Da acceso a quienes atienden, cada uno con su permiso.",
      href: "/equipo",
      action: "Agregar a alguien",
      shortcut: (
        <button type="button" onClick={() => void change({ worksAlone: true })} className="text-sm font-medium text-ink-mid underline-offset-4 hover:text-ink hover:underline">
          Trabajo solo
        </button>
      ),
    },
    { done: alerts, title: "Avisos en este celular", detail: "Te avisa si algo se acaba o alguien te debe, aunque el sistema esté cerrado.", href: "/avisos", action: "Activar avisos" },
  ];
  const finished = steps.filter((step) => step.done);
  const pending = steps.filter((step) => !step.done);
  if (setup.dismissed || pending.length === 0) return null;
  // Only the next step is open; the rest wait in one line, so the day's figures stay in view on a phone.
  const shown = expanded ? pending : pending.slice(0, 1);
  const waiting = expanded ? [] : pending.slice(1);

  return (
    <section aria-label="Para empezar" className="mt-8 border-y border-rule">
      <header className="flex items-center justify-between gap-4 py-3">
        <h2 className="flex items-baseline gap-3 font-display text-[15px] font-semibold">
          Para dejar listo tu negocio
          <span className="font-mono text-xs font-medium text-ink-soft tabular">
            {finished.length}/{steps.length}
          </span>
        </h2>
        <button
          type="button"
          onClick={() => void change({ dismissed: true })}
          aria-label="Ocultar la lista para empezar"
          className="grid size-8 shrink-0 place-items-center rounded-md text-ink-faint transition-colors hover:bg-well hover:text-ink"
        >
          <X className="size-4" aria-hidden />
        </button>
      </header>
      {finished.length > 0 && (
        <p className="flex items-center gap-2 pb-3 text-[13px] text-ink-soft">
          <Check className="size-3.5 shrink-0 text-stamp" strokeWidth={3} aria-hidden />
          Listo: {finished.map((step) => step.title.toLowerCase()).join(", ")}.
        </p>
      )}
      <ul className="divide-y divide-rule-soft border-t border-rule-soft">
        {shown.map((step, index) => (
          <li
            key={step.title}
            className={`grid gap-x-6 gap-y-2 py-3.5 pl-4 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center ${index === 0 ? "shadow-[inset_2px_0_0_var(--sign)]" : ""}`}
          >
            <div className="min-w-0">
              <p className="text-sm font-medium">{step.title}</p>
              <p className="mt-0.5 text-[13px] text-ink-soft">{step.detail}</p>
            </div>
            <div className="flex flex-wrap items-center gap-x-4 gap-y-1">
              {step.shortcut}
              <Link
                href={step.href}
                className={`inline-flex h-9 items-center gap-1.5 rounded-lg px-3 text-sm font-semibold transition-colors ${
                  index === 0 ? "bg-ink text-counter hover:bg-ink/90" : "border border-rule hover:border-rule-strong"
                }`}
              >
                {step.action}
                <ArrowRight className="size-3.5" aria-hidden />
              </Link>
            </div>
          </li>
        ))}
      </ul>
      {waiting.length > 0 && (
        <button
          type="button"
          onClick={() => setExpanded(true)}
          className="flex w-full items-center gap-2 border-t border-rule-soft py-3 pl-4 text-left text-[13px] text-ink-soft transition-colors hover:text-ink"
        >
          <span className="font-medium text-ink-mid">Después:</span>
          <span className="min-w-0 truncate">{waiting.map((step) => step.title).join(" · ")}</span>
          <ChevronDown className="ml-auto size-4 shrink-0" aria-hidden />
        </button>
      )}
      <FormProblem message={problem} />
    </section>
  );
}
