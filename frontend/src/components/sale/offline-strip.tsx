"use client";

import { CloudOff, CloudUpload, LoaderCircle, TriangleAlert } from "lucide-react";
import { useState } from "react";
import { OVERDUE_HOURS } from "@/domain/offline";
import { formatMoney } from "@/domain/money";
import type { OfflineQueue } from "@/lib/offline-sync";
import { Sheet } from "../sheet";

const timeOf = new Intl.DateTimeFormat("es-PE", { dateStyle: "short", timeStyle: "short", timeZone: "America/Lima" });

/**
 * A calm line above the counter: whether the connection is down, what waits on this device, and what the server refused.
 * It says nothing when everything is sent.
 */
export function OfflineStrip({ queue, reachable, personId }: { queue: OfflineQueue; reachable: boolean; personId: string }) {
  const [open, setOpen] = useState(false);
  const { summary } = queue;
  const offline = !queue.online || !reachable;
  const mine = queue.sales.filter((sale) => sale.personId === personId && !sale.failure).length;
  if (!offline && summary.pending === 0 && summary.failed === 0) return null;

  const urgent = summary.failed > 0 || summary.overdue > 0;
  const tone = urgent ? "bg-danger/10 text-danger" : offline ? "bg-notebook-wash text-notebook" : "bg-shelf text-ink-mid";
  const Icon = urgent ? TriangleAlert : offline ? CloudOff : queue.sending ? LoaderCircle : CloudUpload;
  let message: string;
  if (summary.failed > 0) message = summary.failed === 1 ? "1 venta no se pudo subir. Revísala." : `${summary.failed} ventas no se pudieron subir. Revísalas.`;
  else if (summary.overdue > 0) message = `Hay ventas guardadas hace más de ${OVERDUE_HOURS} horas. Conéctate para no perderlas.`;
  else if (offline) message = mine > 0 ? `Sin internet. ${mine === 1 ? "1 venta guardada" : `${mine} ventas guardadas`} en este equipo.` : "Sin internet: tus ventas se guardan en este equipo.";
  else if (queue.sending) message = summary.pending === 1 ? "Subiendo 1 venta…" : `Subiendo ${summary.pending} ventas…`;
  else message = summary.pending === 1 ? "1 venta por subir." : `${summary.pending} ventas por subir.`;

  return (
    <>
      <div role="status" className={`flex items-center justify-between gap-3 px-4 py-2 text-sm font-medium sm:px-6 ${tone}`}>
        <span className="flex min-w-0 items-center gap-2">
          <Icon className={`size-4 shrink-0 ${Icon === LoaderCircle ? "animate-spin" : ""}`} aria-hidden />
          <span className="truncate">{message}</span>
        </span>
        <span className="flex shrink-0 items-center gap-1">
          {!offline && summary.pending > 0 && !queue.sending && (
            <button type="button" onClick={queue.send} className="h-8 rounded-md px-2.5 underline-offset-4 hover:underline">
              Subir ahora
            </button>
          )}
          {queue.sales.length > 0 && (
            <button type="button" onClick={() => setOpen(true)} className="h-8 rounded-md px-2.5 underline-offset-4 hover:underline">
              Ver
            </button>
          )}
        </span>
      </div>
      <Sheet open={open} title="Ventas guardadas en este equipo" onClose={() => setOpen(false)}>
        <p className="text-sm text-ink-soft">Suben solas cuando vuelve la conexión, con su número definitivo. Nunca se borran solas.</p>
        <ul className="mt-4 divide-y divide-rule-soft">
          {queue.sales.map((sale) => (
            <li key={sale.ref} className="py-3">
              <div className="flex items-baseline justify-between gap-3">
                <span className="font-mono text-sm">{sale.ref}</span>
                <span className="font-mono text-sm font-semibold tabular">{formatMoney(sale.totalCents)}</span>
              </div>
              <p className="mt-0.5 truncate text-[13px] text-ink-soft">
                {timeOf.format(new Date(sale.soldAt))} · {sale.summary}
              </p>
              {sale.failure ? (
                <p className="mt-1 text-[13px] font-medium text-danger">No se subió: {sale.failure}</p>
              ) : sale.personId !== personId ? (
                <p className="mt-1 text-[13px] text-ink-soft">Sube cuando ingrese quien la vendió.</p>
              ) : null}
            </li>
          ))}
        </ul>
      </Sheet>
    </>
  );
}
