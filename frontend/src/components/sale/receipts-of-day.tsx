"use client";

import { useEffect, useState } from "react";
import { receiptStatus } from "@/domain/einvoice";
import { formatMoney } from "@/domain/money";
import { api, type ReceiptRow } from "@/lib/api";

const KIND_NAMES: Record<string, string> = { RECEIPT: "Boleta", INVOICE: "Factura", CREDIT_NOTE: "Nota de crédito" };
const TONES = { stamp: "text-stamp", notebook: "text-notebook", danger: "text-danger" } as const;

/**
 * The day's electronic receipts and where each one stands with SUNAT. A business without invoicing has none, and the
 * section does not appear at all.
 */
export function ReceiptsOfDay({ businessId, branchId, day, revision }: { businessId: string; branchId: string; day: string; revision: number }) {
  const [rows, setRows] = useState<ReceiptRow[]>([]);

  useEffect(() => {
    let active = true;
    api.receiptsOfDay(businessId, branchId, day).then(
      (loaded) => active && setRows(loaded),
      () => active && setRows([]),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, day, revision]);

  if (rows.length === 0) return null;
  const pending = rows.filter((row) => row.status === "SIGNED" || row.status === "IN_SUMMARY").length;
  const refused = rows.filter((row) => row.status === "REJECTED").length;

  return (
    <section aria-label="Comprobantes electrónicos" className="mt-8">
      <h2 className="font-display text-[15px] font-semibold text-ink">Comprobantes electrónicos</h2>
      <p className="text-sm text-ink-soft">
        {rows.length} emitidos
        {pending > 0 ? ` · ${pending} enviándose (las boletas van en el resumen del día siguiente)` : ""}
        {refused > 0 ? ` · ${refused} rechazados` : ""}
      </p>
      <ul className="mt-2 divide-y divide-rule">
        {rows.map((row) => {
          const state = receiptStatus(row.status);
          return (
            <li key={row.id} className="grid grid-cols-[minmax(0,1fr)_auto] gap-x-3 py-2.5">
              <span className="min-w-0">
                <span className="block truncate font-medium">
                  {KIND_NAMES[row.kind] ?? row.kind} <span className="font-mono text-[13px]">{row.series}-{row.number}</span>
                </span>
                <span className="block truncate text-[13px] text-ink-soft">{row.buyerName}</span>
                {row.status === "REJECTED" && row.responseNote && <span className="block text-[13px] text-danger">{row.responseNote}</span>}
                <span className="mt-0.5 flex gap-3 text-[13px] font-medium">
                  <a href={`/api/v1/businesses/${businessId}/einvoice/receipts/${row.id}/xml`} download className="text-notebook hover:underline">
                    XML
                  </a>
                  {(row.status === "ACCEPTED" || row.status === "OBSERVED") && (
                    <a href={`/api/v1/businesses/${businessId}/einvoice/receipts/${row.id}/constancy`} download className="text-notebook hover:underline">
                      Constancia de SUNAT
                    </a>
                  )}
                </span>
              </span>
              <span className="text-right">
                <span className="block font-mono text-[15px] font-semibold tabular">{formatMoney(row.payableCents)}</span>
                <span className={`block text-[13px] font-medium ${TONES[state.tone]}`}>{state.label}</span>
              </span>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
