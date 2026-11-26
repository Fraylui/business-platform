"use client";

import { LoaderCircle, Search, UserRound, X } from "lucide-react";
import { useState } from "react";
import { useCustomerSearch } from "@/components/customers/use-customer-search";
import { Sheet } from "../sheet";

/** The customer a sale is for: their kind of customer sets the price of every line. */
export interface SaleCustomer {
  id: string;
  name: string;
  typeId: string | null;
  typeName: string | null;
}

interface CustomerForSaleProps {
  businessId: string;
  customer: SaleCustomer | null;
  onChange: (customer: SaleCustomer | null) => void;
  /** Without a connection the customer list cannot be searched; the choice already made stays. */
  searchable: boolean;
}

/** "¿Para quién?": a quiet row above the sale. Picking a customer reprices the lines; nobody means público general. */
export function CustomerForSale({ businessId, customer, onChange, searchable }: CustomerForSaleProps) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <div className="flex min-h-12 items-center gap-2 border-b border-rule-soft py-1.5">
        <UserRound className="size-4 shrink-0 text-ink-soft" aria-hidden />
        <button
          type="button"
          disabled={!searchable}
          onClick={() => setOpen(true)}
          className="flex min-h-11 min-w-0 flex-1 items-center gap-2 rounded-lg px-1 text-left hover:bg-shelf disabled:opacity-60"
        >
          <span className="shrink-0 text-sm text-ink-soft">Para</span>
          <span className="min-w-0 truncate font-semibold">{customer ? customer.name : "Público general"}</span>
          {customer?.typeName && (
            <span className="shrink-0 rounded-md bg-stamp-wash px-1.5 py-0.5 text-xs font-semibold text-stamp">{customer.typeName}</span>
          )}
        </button>
        {customer && (
          <button
            type="button"
            onClick={() => onChange(null)}
            aria-label="Vender a público general"
            className="grid size-11 shrink-0 place-items-center rounded-lg text-ink-soft hover:bg-shelf hover:text-ink"
          >
            <X className="size-4" aria-hidden />
          </button>
        )}
      </div>
      <Sheet open={open} title="¿Para quién es la venta?" onClose={() => setOpen(false)}>
        {open && (
          <Picker
            businessId={businessId}
            onPick={(picked) => {
              setOpen(false);
              onChange(picked);
            }}
          />
        )}
      </Sheet>
    </>
  );
}

function Picker({ businessId, onPick }: { businessId: string; onPick: (customer: SaleCustomer) => void }) {
  const [typed, setTyped] = useState("");
  const { items, problem } = useCustomerSearch(businessId, typed.trim());
  return (
    <div className="px-5 py-4">
      <div className="relative">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-5 -translate-y-1/2 text-ink-soft" aria-hidden />
        <input
          type="search"
          value={typed}
          onChange={(event) => setTyped(event.target.value)}
          autoFocus
          aria-label="Buscar cliente por nombre, apellido o celular"
          placeholder="Nombre o celular"
          autoComplete="off"
          className="h-14 w-full rounded-xl border border-rule bg-well pr-3 pl-10 text-lg outline-none focus:border-ink"
        />
      </div>
      <p className="mt-2 text-sm text-ink-soft">Los clientes con un tipo, como “Maestro de obra”, pagan su precio en toda la venta.</p>
      {problem && (
        <p role="alert" className="mt-2 font-semibold text-danger">
          {problem}
        </p>
      )}
      {!items ? (
        <LoaderCircle className="mx-auto mt-6 size-6 animate-spin text-ink-soft" aria-label="Buscando" />
      ) : items.length === 0 ? (
        <p className="mt-4 rounded-xl border border-dashed border-rule px-4 py-3 text-ink-mid">
          No hay clientes con ese nombre. Regístralo en Clientes para darle un tipo.
        </p>
      ) : (
        <ul className="mt-2 divide-y divide-rule">
          {items.map((customer) => (
            <li key={customer.id}>
              <button
                type="button"
                onClick={() =>
                  onPick({ id: customer.id, name: customer.displayName, typeId: customer.customerTypeId ?? null, typeName: customer.customerTypeName ?? null })
                }
                className="flex min-h-14 w-full items-center justify-between gap-3 py-2 text-left hover:bg-shelf"
              >
                <span className="min-w-0">
                  <span className="block font-semibold break-words">{customer.displayName}</span>
                  {customer.phone && <span className="block text-sm text-ink-soft">{customer.phone}</span>}
                </span>
                {customer.customerTypeName && (
                  <span className="shrink-0 rounded-md bg-stamp-wash px-1.5 py-0.5 text-xs font-semibold text-stamp">{customer.customerTypeName}</span>
                )}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
