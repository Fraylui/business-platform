"use client";

import { LoaderCircle, Search, UserPlus } from "lucide-react";
import { useState } from "react";
import { CustomerForm } from "@/components/customers/customer-form";
import { useCustomerSearch } from "@/components/customers/use-customer-search";
import type { ReceiptCustomer } from "@/domain/einvoice";
import { api, errorMessage } from "@/lib/api";
import { Sheet } from "../sheet";

const DOCUMENT_NAMES = { DNI: "DNI", RUC: "RUC", CE: "C.E." } as const;

/**
 * Who the receipt is made out to: a customer of the list, found by name, document or phone, or a new one saved with
 * every part of the name in its own field, so they never have to be typed again.
 */
export function ReceiptCustomerPicker({ open, businessId, invoice, onClose, onPick }: {
  open: boolean;
  businessId: string;
  invoice: boolean;
  onClose: () => void;
  onPick: (customer: ReceiptCustomer) => void;
}) {
  return (
    <Sheet open={open} title={invoice ? "¿A qué empresa facturas?" : "¿A quién va la boleta?"} onClose={onClose}>
      {open && <Picker businessId={businessId} invoice={invoice} onPick={onPick} />}
    </Sheet>
  );
}

function Picker({ businessId, invoice, onPick }: { businessId: string; invoice: boolean; onPick: (customer: ReceiptCustomer) => void }) {
  const [typed, setTyped] = useState("");
  const [creating, setCreating] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const text = typed.trim();
  const { items, problem } = useCustomerSearch(businessId, text);

  const saved = async (customerId: string) => {
    try {
      const customer = await api.customer(businessId, customerId);
      onPick({ id: customer.id, displayName: customer.displayName, documentType: customer.documentType, documentNumber: customer.documentNumber });
    } catch (reason) {
      setFailure(errorMessage(reason));
    }
  };

  if (creating) {
    return (
      <div className="px-5 py-4">
        <CustomerForm businessId={businessId} customer={null} canSetLimit={false} startName={text} startKind={invoice ? "COMPANY" : "PERSON"} onSaved={(id) => void saved(id)} />
        {failure && <p role="alert" className="mt-2 font-semibold text-danger">{failure}</p>}
      </div>
    );
  }

  return (
    <div className="px-5 py-4">
      <div className="relative">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-5 -translate-y-1/2 text-ink-soft" aria-hidden />
        <input
          type="search"
          value={typed}
          onChange={(event) => setTyped(event.target.value)}
          autoFocus
          aria-label="Buscar cliente por nombre, DNI, RUC o celular"
          placeholder={invoice ? "Razón social o RUC" : "Nombre o DNI"}
          autoComplete="off"
          className="h-14 w-full rounded-xl border border-rule bg-well pr-3 pl-10 text-lg outline-none focus:border-notebook"
        />
      </div>

      <button
        type="button"
        onClick={() => setCreating(true)}
        className="mt-3 flex h-14 w-full items-center gap-3 rounded-xl border border-dashed border-rule-strong px-4 text-left font-semibold"
      >
        <UserPlus className="size-5" aria-hidden />
        {invoice ? "Nueva empresa" : "Nuevo cliente"}
      </button>

      {(problem || failure) && (
        <p role="alert" className="mt-2 font-semibold text-danger">
          {problem ?? failure}
        </p>
      )}

      {!items ? (
        <LoaderCircle className="mx-auto mt-6 size-6 animate-spin text-ink-soft" aria-label="Buscando" />
      ) : (
        <ul className="mt-2 divide-y divide-rule">
          {items.map((customer) => {
            const lacksRuc = invoice && customer.documentType !== "RUC";
            return (
              <li key={customer.id}>
                <button
                  type="button"
                  onClick={() => onPick({ id: customer.id, displayName: customer.displayName, documentType: customer.documentType, documentNumber: customer.documentNumber })}
                  className="flex min-h-14 w-full items-center justify-between gap-3 py-2 text-left hover:bg-shelf"
                >
                  <span className="min-w-0">
                    <span className="block font-semibold break-words">{customer.displayName}</span>
                    <span className={`block text-sm ${lacksRuc ? "text-warn" : "text-ink-soft"}`}>
                      {customer.documentType && customer.documentNumber
                        ? `${DOCUMENT_NAMES[customer.documentType]} ${customer.documentNumber}`
                        : "Sin documento"}
                      {lacksRuc ? " · no sirve para factura" : ""}
                    </span>
                  </span>
                </button>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
