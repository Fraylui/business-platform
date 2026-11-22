"use client";

import { ANONYMOUS_LIMIT_CENTS, receiptProblem, type BuyerDocument, type DocumentChoice, type ReceiptPick } from "@/domain/einvoice";

const KINDS: { value: DocumentChoice; label: string }[] = [
  { value: "TICKET", label: "Ticket" },
  { value: "RECEIPT", label: "Boleta" },
  { value: "INVOICE", label: "Factura" },
];

/**
 * Which document the customer takes, right above the charge button. It appears only for businesses with electronic
 * invoicing, and asks for the buyer only when the document needs one.
 */
export function ReceiptChoice({ pick, totalCents, allowInvoice, allowReceipt, onChange }: {
  pick: ReceiptPick;
  totalCents: number;
  allowInvoice: boolean;
  allowReceipt: boolean;
  onChange: (pick: ReceiptPick) => void;
}) {
  const problem = pick.kind === "TICKET" ? null : receiptProblem(pick, totalCents);
  const asksBuyer = pick.kind === "INVOICE" || (pick.kind === "RECEIPT" && (pick.documentType !== "NONE" || totalCents > ANONYMOUS_LIMIT_CENTS));
  const set = (patch: Partial<ReceiptPick>) => onChange({ ...pick, ...patch });
  const inputClass = "h-11 w-full rounded-lg border border-rule bg-well px-3 outline-none focus:border-notebook";

  return (
    <section aria-label="Comprobante" className="mt-2">
      <div role="radiogroup" aria-label="Comprobante" className="grid grid-cols-3 gap-1 rounded-xl bg-well p-1">
        {KINDS.filter((kind) => kind.value === "TICKET" || (kind.value === "RECEIPT" ? allowReceipt : allowInvoice)).map((kind) => {
          const selected = pick.kind === kind.value;
          return (
            <button
              key={kind.value}
              type="button"
              role="radio"
              aria-checked={selected}
              onClick={() => set({ kind: kind.value, documentType: kind.value === "INVOICE" ? "RUC" : "NONE", documentNumber: "", name: "" })}
              className={`h-10 rounded-lg text-sm font-semibold transition-colors ${selected ? "bg-shelf-raised text-ink shadow-lift" : "text-ink-mid hover:text-ink"}`}
            >
              {kind.label}
            </button>
          );
        })}
      </div>

      {pick.kind === "RECEIPT" && !asksBuyer && (
        <button type="button" onClick={() => set({ documentType: "DNI" })} className="mt-1.5 h-9 text-sm font-semibold text-notebook">
          + Poner DNI del cliente
        </button>
      )}

      {asksBuyer && (
        <div className="mt-1.5 grid grid-cols-[minmax(0,2fr)_minmax(0,3fr)] gap-1.5">
          {pick.kind === "RECEIPT" ? (
            <div className="flex min-w-0 gap-1">
              <label className="sr-only" htmlFor="buyer-doc-type">
                Tipo de documento
              </label>
              <select
                id="buyer-doc-type"
                value={pick.documentType}
                onChange={(event) => set({ documentType: event.target.value as BuyerDocument })}
                className="h-11 w-20 shrink-0 rounded-lg border border-rule bg-well px-1.5 text-sm"
              >
                <option value="DNI">DNI</option>
                <option value="FOREIGNER_CARD">C.E.</option>
                <option value="PASSPORT">Pas.</option>
                <option value="RUC">RUC</option>
              </select>
              <input
                aria-label="Número de documento"
                value={pick.documentNumber}
                onChange={(event) => set({ documentNumber: event.target.value.replace(/\s/g, "").slice(0, 15) })}
                inputMode={pick.documentType === "DNI" || pick.documentType === "RUC" ? "numeric" : "text"}
                autoComplete="off"
                placeholder="Número"
                className={`${inputClass} min-w-0 font-mono`}
              />
            </div>
          ) : (
            <input
              aria-label="RUC del cliente"
              value={pick.documentNumber}
              onChange={(event) => set({ documentNumber: event.target.value.replace(/\D/g, "").slice(0, 11) })}
              inputMode="numeric"
              autoComplete="off"
              placeholder="RUC"
              className={`${inputClass} font-mono`}
            />
          )}
          <input
            aria-label={pick.kind === "INVOICE" ? "Razón social" : "Nombre del cliente"}
            value={pick.name}
            onChange={(event) => set({ name: event.target.value.slice(0, 200) })}
            autoComplete="off"
            placeholder={pick.kind === "INVOICE" ? "Razón social" : "Nombre"}
            className={inputClass}
          />
        </div>
      )}
      {problem && (pick.documentNumber || pick.name || totalCents > ANONYMOUS_LIMIT_CENTS) && <p className="mt-1 text-sm font-semibold text-warn">{problem}</p>}
    </section>
  );
}
