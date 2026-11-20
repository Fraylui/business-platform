"use client";

import { LoaderCircle } from "lucide-react";
import { useState } from "react";
import { formatDate } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import type { UnregisteredGroup } from "@/domain/unregistered";

const limaDate = (instant: string) => new Intl.DateTimeFormat("en-CA", { timeZone: "America/Lima" }).format(new Date(instant));

interface PendingRegistrationProps {
  groups: UnregisteredGroup[];
  onRegister: (group: UnregisteredGroup) => void;
  onDismiss: (group: UnregisteredGroup) => Promise<void>;
}

/** What was sold as a misc item. Registering it does not change past sales or take stock from them. */
export function PendingRegistration({ groups, onRegister, onDismiss }: PendingRegistrationProps) {
  const [dismissing, setDismissing] = useState<string | null>(null);

  if (groups.length === 0) {
    return <p className="px-5 py-8 text-center text-ink-mid">No hay productos por registrar.</p>;
  }

  return (
    <div className="px-5 py-4">
      <p className="text-sm text-ink-soft">Se vendieron sin estar registrados. Las ventas ya hechas no cambian y no descuentan stock.</p>
      <ul className="mt-2 divide-y divide-rule">
        {groups.map((group) => {
          const units = group.quantity / 1000;
          return (
            <li key={group.key} className="py-3">
              <div className="flex items-start justify-between gap-3">
                <p className="min-w-0 font-semibold break-words">{group.name}</p>
                <p className="shrink-0 font-display text-2xl leading-none font-semibold tabular">{formatMoney(group.lastPriceCents)}</p>
              </div>
              <p className="mt-0.5 text-sm text-ink-soft">
                {units} {units === 1 ? "unidad vendida" : "unidades vendidas"} · última el {formatDate(limaDate(group.lastSoldAt))}
                {group.sellers.length > 0 && ` · ${group.sellers.join(", ")}`}
              </p>
              <div className="mt-2 flex flex-wrap gap-2">
                <button type="button" onClick={() => onRegister(group)} className="h-11 rounded-lg bg-ink px-4 font-semibold text-counter">
                  Registrar
                </button>
                <button
                  type="button"
                  disabled={dismissing !== null}
                  onClick={async () => {
                    setDismissing(group.key);
                    try {
                      await onDismiss(group);
                    } finally {
                      setDismissing(null);
                    }
                  }}
                  className="inline-flex h-11 items-center gap-2 rounded-lg border border-rule-strong px-4 font-semibold disabled:opacity-50"
                >
                  {dismissing === group.key && <LoaderCircle className="size-4 animate-spin" aria-hidden />}
                  No registrar
                </button>
              </div>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
