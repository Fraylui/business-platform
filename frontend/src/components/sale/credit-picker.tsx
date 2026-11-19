"use client";

import { LoaderCircle, Search, UserPlus } from "lucide-react";
import { useEffect, useState } from "react";
import { formatMoney } from "@/domain/money";
import { api, errorMessage, newIdempotencyKey, type CustomerSummary } from "@/lib/api";
import { Sheet } from "../sheet";

interface CreditPickerProps {
  open: boolean;
  businessId: string;
  onClose: () => void;
  onPick: (customer: { id: string; displayName: string; balanceCents: number; creditLimitCents: number | null }) => void;
}

/** Finds who the sale is lent to, or notes a new customer with only their first names. */
export function CreditPicker({ open, businessId, onClose, onPick }: CreditPickerProps) {
  return (
    <Sheet open={open} title="¿A quién le fías?" onClose={onClose}>
      {open && <Picker businessId={businessId} onPick={onPick} />}
    </Sheet>
  );
}

function Picker({ businessId, onPick }: { businessId: string; onPick: CreditPickerProps["onPick"] }) {
  const [typed, setTyped] = useState("");
  const [found, setFound] = useState<{ text: string; items: CustomerSummary[] } | null>(null);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  const text = typed.trim();

  useEffect(() => {
    let active = true;
    const timer = window.setTimeout(() => {
      api.customers(businessId, text).then(
        (items) => {
          if (active) setFound({ text, items });
        },
        (reason: unknown) => {
          if (active) setProblem(errorMessage(reason));
        },
      );
    }, 180);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [businessId, text]);

  const createNew = async () => {
    setBusy(true);
    setProblem(null);
    try {
      const { id } = await api.createCustomer(businessId, { kind: "PERSON", name: { firstNames: text } }, key);
      onPick({ id, displayName: text.replace(/\s+/g, " "), balanceCents: 0, creditLimitCents: null });
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  const items = found?.text === text ? found.items : null;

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
          className="h-14 w-full rounded-xl border border-rule bg-well pr-3 pl-10 text-lg outline-none focus:border-notebook"
        />
      </div>

      {text && (
        <button
          type="button"
          disabled={busy}
          onClick={() => void createNew()}
          className="mt-3 flex h-14 w-full items-center gap-3 rounded-xl border border-dashed border-rule-strong px-4 text-left font-semibold disabled:opacity-50"
        >
          {busy ? <LoaderCircle className="size-5 animate-spin" aria-hidden /> : <UserPlus className="size-5" aria-hidden />}
          <span className="min-w-0 truncate">Anotar cliente nuevo: “{text}”</span>
        </button>
      )}

      {problem && (
        <p role="alert" className="mt-2 font-semibold text-danger">
          {problem}
        </p>
      )}

      {!items ? (
        <LoaderCircle className="mx-auto mt-6 size-6 animate-spin text-ink-soft" aria-label="Buscando" />
      ) : (
        <ul className="mt-2 divide-y divide-rule">
          {items.map((customer) => (
            <li key={customer.id}>
              <button
                type="button"
                onClick={() =>
                  onPick({ id: customer.id, displayName: customer.displayName, balanceCents: customer.balanceCents, creditLimitCents: customer.creditLimitCents ?? null })
                }
                className="flex min-h-14 w-full items-center justify-between gap-3 py-2 text-left hover:bg-shelf"
              >
                <span className="min-w-0">
                  <span className="block font-semibold break-words">{customer.displayName}</span>
                  {customer.phone && <span className="block text-sm text-ink-soft">{customer.phone}</span>}
                </span>
                <span className={`shrink-0 text-right text-sm font-semibold tabular ${customer.balanceCents > 0 ? "text-danger" : "text-ink-soft"}`}>
                  {customer.balanceCents > 0 ? `Debe ${formatMoney(customer.balanceCents)}` : "No debe"}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
