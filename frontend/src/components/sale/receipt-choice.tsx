"use client";

import { UserRound, X } from "lucide-react";
import { useState } from "react";
import { receiptProblem, type DocumentChoice, type ReceiptPick } from "@/domain/einvoice";
import { ReceiptCustomerPicker } from "./receipt-customer-picker";

const KINDS: { value: DocumentChoice; label: string }[] = [
  { value: "TICKET", label: "Ticket" },
  { value: "RECEIPT", label: "Boleta" },
  { value: "INVOICE", label: "Factura" },
];

/**
 * Which document the customer takes, right above the charge button. It appears only for businesses with electronic
 * invoicing. The buyer is a customer of the list, so their names are never typed twice; a sale on credit already
 * names the customer who owes.
 */
export function ReceiptChoice({ businessId, pick, totalCents, allowInvoice, allowReceipt, lentTo, onChange }: {
  businessId: string;
  pick: ReceiptPick;
  totalCents: number;
  allowInvoice: boolean;
  allowReceipt: boolean;
  /** The customer this sale is lent to, when it is on credit. */
  lentTo: string | null;
  onChange: (pick: ReceiptPick) => void;
}) {
  const [picking, setPicking] = useState(false);
  const problem = pick.kind === "TICKET" ? null : receiptProblem(pick, totalCents, lentTo);
  const named = pick.customer?.displayName ?? lentTo;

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
              onClick={() => onChange({ kind: kind.value, customer: kind.value === "TICKET" ? null : pick.customer })}
              className={`h-10 rounded-lg text-sm font-semibold transition-colors ${selected ? "bg-shelf-raised text-ink shadow-lift" : "text-ink-mid hover:text-ink"}`}
            >
              {kind.label}
            </button>
          );
        })}
      </div>

      {pick.kind !== "TICKET" && (
        <div className="mt-1.5 flex min-h-11 items-center gap-2 rounded-lg border border-rule px-3">
          <UserRound className="size-4 shrink-0 text-ink-soft" aria-hidden />
          <button type="button" onClick={() => setPicking(true)} className="min-w-0 flex-1 truncate py-2 text-left text-sm font-semibold">
            {named ?? (pick.kind === "INVOICE" ? "Elegir empresa con RUC" : "Cliente varios · elegir cliente")}
          </button>
          {pick.customer && (
            <button type="button" aria-label="Quitar cliente" onClick={() => onChange({ ...pick, customer: null })} className="grid size-8 place-items-center rounded-md text-ink-soft">
              <X className="size-4" aria-hidden />
            </button>
          )}
        </div>
      )}
      {problem && <p className="mt-1 text-sm font-semibold text-warn">{problem}</p>}

      <ReceiptCustomerPicker
        open={picking}
        businessId={businessId}
        invoice={pick.kind === "INVOICE"}
        onClose={() => setPicking(false)}
        onPick={(customer) => {
          onChange({ ...pick, customer });
          setPicking(false);
        }}
      />
    </section>
  );
}
