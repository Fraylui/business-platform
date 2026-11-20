"use client";

import { LoaderCircle } from "lucide-react";
import { useRef, useState } from "react";
import { parseMoney } from "@/domain/money";
import { api, errorMessage, newIdempotencyKey } from "@/lib/api";
import { Sheet } from "../sheet";

interface OpenRegisterProps {
  open: boolean;
  businessId: string;
  branchId: string;
  onClose: () => void;
  onOpened: () => void;
}

/** Asks for the starting cash only in branches that work with an open register. */
export function OpenRegister({ open, businessId, branchId, onClose, onOpened }: OpenRegisterProps) {
  const [amount, setAmount] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const key = useRef(newIdempotencyKey());
  const cents = amount ? parseMoney(amount) : 0;

  const submit = async () => {
    if (cents === null || busy) return;
    setBusy(true);
    setProblem(null);
    try {
      await api.openCashSession(businessId, branchId, { openingCents: cents }, key.current);
      key.current = newIdempotencyKey();
      setAmount("");
      onOpened();
    } catch (failure) {
      setProblem(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Sheet open={open} title="Abrir caja" onClose={onClose}>
      <form
        className="px-5 py-4"
        onSubmit={(event) => {
          event.preventDefault();
          void submit();
        }}
      >
        <label htmlFor="opening-cash" className="font-semibold">
          ¿Con cuánto sencillo empiezas?
        </label>
        <input
          id="opening-cash"
          autoFocus
          value={amount}
          onChange={(event) => setAmount(event.target.value.replace(/[^\d.,]/g, ""))}
          inputMode="decimal"
          autoComplete="off"
          placeholder="0.00"
          className="mt-2 h-14 w-full rounded-xl border border-rule bg-well px-4 font-mono text-xl outline-none focus:border-notebook"
        />
        {problem && (
          <p role="alert" className="mt-2 font-semibold text-danger">
            {problem}
          </p>
        )}
        <button
          type="submit"
          disabled={cents === null || busy}
          className="mt-4 flex h-14 w-full items-center justify-center gap-2 rounded-xl bg-ink font-semibold text-counter disabled:opacity-35"
        >
          {busy && <LoaderCircle className="size-5 animate-spin" aria-hidden />}
          Abrir caja
        </button>
      </form>
    </Sheet>
  );
}
