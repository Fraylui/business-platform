"use client";

import { ArrowRight } from "lucide-react";
import { sampleBusinesses, type SampleBusiness } from "@/data/businesses";
import { formatMoney } from "@/domain/sale";

const sampleLines: Record<string, string> = {
  store: "Arroz por cuarto, huevos, polos y aceite de moto",
  pharmacy: "Pastillas sueltas, blísteres, lotes y bazar",
  parts: "Aceite a granel, baterías con serie y servicios",
  barber: "Cortes con barbero, combos y productos",
};

export function BusinessPicker({ onPick }: { onPick: (business: SampleBusiness) => void }) {
  return (
    <main className="mx-auto flex min-h-dvh w-full max-w-5xl flex-col justify-center px-4 py-10 sm:px-8">
      <p className="font-mono text-xs tracking-wide text-ink-soft">PROTOTIPO · DATOS DE EJEMPLO</p>
      <h1 className="mt-3 max-w-3xl font-display text-6xl leading-none font-black tracking-tight uppercase sm:text-8xl">
        ¿Qué negocio atiendes hoy?
      </h1>
      <p className="mt-4 max-w-xl text-lg text-ink-mid">
        Elige uno y haz tu primera venta, como si tuvieras un cliente esperando.
      </p>

      <ul className="mt-9 divide-y divide-rule border-y border-rule">
        {sampleBusinesses.map((business) => {
          const cheapest = Math.min(...business.catalog.map((item) => item.priceCents));
          return (
            <li key={business.id}>
              <button
                type="button"
                onClick={() => onPick(business)}
                className="group grid w-full grid-cols-[1fr_auto] items-center gap-x-4 py-4 text-left transition-colors hover:bg-shelf sm:grid-cols-[13rem_1fr_auto] sm:px-3"
              >
                <span className="font-display text-3xl leading-none font-extrabold uppercase">{business.activity}</span>
                <span className="col-start-1 row-start-2 mt-1 text-sm text-ink-soft sm:col-start-2 sm:row-start-1 sm:mt-0 sm:text-base">
                  <span className="font-semibold text-ink-mid">{business.tradeName}</span>
                  <span className="hidden sm:inline"> — </span>
                  <span className="block sm:inline">{sampleLines[business.id]}</span>
                  <span className="sr-only"> Precios desde {formatMoney(cheapest)}.</span>
                </span>
                <span className="col-start-2 row-span-2 row-start-1 grid size-12 place-items-center rounded-full bg-sign text-on-sign transition-transform group-hover:translate-x-1 sm:col-start-3 sm:row-span-1">
                  <ArrowRight className="size-5" aria-hidden />
                </span>
              </button>
            </li>
          );
        })}
      </ul>
    </main>
  );
}
