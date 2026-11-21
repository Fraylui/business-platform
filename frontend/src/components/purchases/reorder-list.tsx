"use client";

import { Copy, MessageCircle } from "lucide-react";
import { useEffect, useState } from "react";
import { FormProblem } from "@/components/inventory/controls";
import { Empty, Loading, Section } from "@/components/ui/page";
import { whatsappLink } from "@/domain/customers";
import { formatStock, type StockUnit } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import { lastsFor, orderAmount, orderMessage } from "@/domain/reorder";
import { api, errorMessage, type ReorderList as Suggestions } from "@/lib/api";

const COVERS = [7, 14, 30] as const;

/** What to buy again, one supplier at a time, with the order ready to send. */
export function ReorderList({ businessId, branchId, tradeName, onNotice }: { businessId: string; branchId: string; tradeName: string; onNotice: (message: string) => void }) {
  const [days, setDays] = useState<number>(14);
  const [list, setList] = useState<{ days: number; value: Suggestions } | null>(null);
  const [failure, setFailure] = useState<{ days: number; message: string } | null>(null);

  useEffect(() => {
    let active = true;
    api.reorder(businessId, branchId, days).then(
      (value) => active && setList({ days, value }),
      (reason: unknown) => active && setFailure({ days, message: errorMessage(reason) }),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, days]);

  async function copy(text: string) {
    try {
      await navigator.clipboard.writeText(text);
      onNotice("Pedido copiado");
    } catch {
      onNotice("No se pudo copiar; usa el botón de WhatsApp.");
    }
  }

  return (
    <div className="mt-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="max-w-xl text-sm text-ink-soft">Según lo que vendiste en las últimas cuatro semanas y el mínimo de cada producto. Lo de siempre, del proveedor de siempre.</p>
        <div role="group" aria-label="Que alcance para" className="flex rounded-lg bg-well p-0.5">
          {COVERS.map((cover) => (
            <button
              key={cover}
              type="button"
              aria-pressed={days === cover}
              onClick={() => setDays(cover)}
              className={`h-8 rounded-md px-3 text-sm transition-colors ${days === cover ? "bg-shelf-raised font-medium text-ink shadow-lift" : "text-ink-soft hover:text-ink"}`}
            >
              {cover} días
            </button>
          ))}
        </div>
      </div>
      <FormProblem message={failure?.days === days ? failure.message : null} />

      {failure?.days === days ? null : list?.days !== days ? (
        <Loading shape="list" />
      ) : list.value.groups.length === 0 ? (
        <Empty title="No hace falta pedir nada" detail={`Lo que tienes alcanza para ${days} días y nada está bajo su mínimo.`} />
      ) : (
        <div className="mt-6 space-y-10">
          {list.value.groups.map((group) => {
            const message = orderMessage(group.supplierName, tradeName, group.items);
            return (
              <Section
                key={group.supplierId ?? "none"}
                title={group.supplierName ?? "Sin proveedor registrado"}
                note={group.supplierId ? (group.costCents != null ? `Costaría unos ${formatMoney(group.costCents)}, como la última compra.` : undefined) : "Nunca se registró a quién se le compró."}
                action={
                  <div className="flex gap-1">
                    <button type="button" onClick={() => void copy(message)} className="inline-flex h-8 items-center gap-1.5 rounded-md px-2 text-[13px] font-medium text-ink-soft hover:bg-well hover:text-ink">
                      <Copy className="size-3.5" aria-hidden />
                      Copiar
                    </button>
                    {group.phone && (
                      <a
                        href={whatsappLink(group.phone, message)}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="inline-flex h-8 items-center gap-1.5 rounded-md bg-ink px-2.5 text-[13px] font-medium text-counter hover:opacity-90"
                      >
                        <MessageCircle className="size-3.5" aria-hidden />
                        Pedir por WhatsApp
                      </a>
                    )}
                  </div>
                }
              >
                <ul className="divide-y divide-rule-soft">
                  {group.items.map((item) => (
                    <li key={item.variantId} className="flex items-baseline justify-between gap-3 py-2.5">
                      <span className="min-w-0">
                        <span className="block truncate font-medium">{item.name}</span>
                        <span className={`block text-[13px] ${item.daysLeft != null && item.daysLeft <= 3 ? "font-medium text-danger" : "text-ink-soft"}`}>
                          Quedan {formatStock(item.stock, item.unit as StockUnit)} · {lastsFor(item.daysLeft)}
                        </span>
                      </span>
                      <span className="shrink-0 text-right">
                        <span className="block font-mono text-sm font-semibold tabular">{orderAmount(item)}</span>
                        {item.costCents != null && <span className="block font-mono text-[13px] text-ink-soft tabular">{formatMoney(item.costCents)}</span>}
                      </span>
                    </li>
                  ))}
                </ul>
              </Section>
            );
          })}
        </div>
      )}
    </div>
  );
}
