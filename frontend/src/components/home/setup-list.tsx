"use client";

import { ArrowRight, Check, X } from "lucide-react";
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
    { done: setup.firstSale, title: "Tu primera venta", detail: "Cobra una venta en el mostrador; el ticket sale al instante.", href: "/", action: "Ir a vender" },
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
  const done = steps.filter((step) => step.done).length;
  if (setup.dismissed || done === steps.length) return null;
  const next = steps.findIndex((step) => !step.done);

  return (
    <section aria-label="Para empezar" className="mt-8 rounded-2xl border border-rule bg-shelf-raised p-5 shadow-lift sm:p-6">
      <div className="flex items-start justify-between gap-4">
        <div>
          <h2 className="font-display text-base font-semibold">Para empezar</h2>
          <p className="mt-0.5 text-sm text-ink-soft">
            {done} de {steps.length} listos. Cada paso se marca solo cuando lo haces.
          </p>
        </div>
        <button
          type="button"
          onClick={() => void change({ dismissed: true })}
          aria-label="Ocultar la lista para empezar"
          className="grid size-9 shrink-0 place-items-center rounded-lg text-ink-soft hover:bg-well hover:text-ink"
        >
          <X className="size-4" aria-hidden />
        </button>
      </div>
      <div className="mt-4 h-1 overflow-hidden rounded-full bg-well" aria-hidden>
        <div className="h-full rounded-full bg-stamp transition-[width] duration-300" style={{ width: `${(done / steps.length) * 100}%` }} />
      </div>
      <ol className="mt-4 divide-y divide-rule-soft">
        {steps.map((step, index) => (
          <li key={step.title} className="flex items-start gap-3 py-3">
            <span
              className={`mt-0.5 grid size-6 shrink-0 place-items-center rounded-full font-mono text-xs font-semibold ${
                step.done ? "bg-stamp text-white" : index === next ? "bg-ink text-counter" : "bg-well text-ink-soft"
              }`}
            >
              {step.done ? <Check className="size-3.5" strokeWidth={3} aria-label="Listo" /> : index + 1}
            </span>
            <div className="min-w-0 flex-1">
              <p className={`text-sm font-medium ${step.done ? "text-ink-soft line-through decoration-ink-faint" : ""}`}>{step.title}</p>
              {!step.done && <p className="mt-0.5 text-[13px] text-ink-soft">{step.detail}</p>}
              {!step.done && (
                <div className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1">
                  <Link
                    href={step.href}
                    className={`inline-flex items-center gap-1.5 text-sm font-semibold ${index === next ? "text-ink" : "text-ink-mid"} underline-offset-4 hover:underline`}
                  >
                    {step.action}
                    <ArrowRight className="size-3.5" aria-hidden />
                  </Link>
                  {step.shortcut}
                </div>
              )}
            </div>
          </li>
        ))}
      </ol>
      <FormProblem message={problem} />
    </section>
  );
}
