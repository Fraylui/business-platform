"use client";

import { useState } from "react";
import { Chips, FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { Sheet } from "@/components/sheet";
import { PAYMENT_METHODS, toSaleInput, type CounterLine } from "@/domain/counter";
import { todayInPeru } from "@/domain/inventory";
import { addDays } from "@/domain/layaways";
import { formatMoney, parseMoney } from "@/domain/money";
import { api, ApiError, errorMessage, newIdempotencyKey, type Layaway, type PaymentMethod } from "@/lib/api";

interface HoldFormProps {
  open: boolean;
  businessId: string;
  branchId: string;
  lines: CounterLine[];
  totalCents: number;
  onClose: () => void;
  onHeld: (layaway: Layaway) => void;
  onNeedsRegister: () => void;
}

/** Holds what is on the counter for a customer who leaves a deposit and pays the rest later. */
export function HoldForm(props: HoldFormProps) {
  return (
    <Sheet open={props.open} title="Separar" onClose={props.onClose}>
      {props.open && <HoldFields {...props} />}
    </Sheet>
  );
}

function HoldFields({ businessId, branchId, lines, totalCents, onHeld, onNeedsRegister }: HoldFormProps) {
  const today = todayInPeru();
  const [firstNames, setFirstNames] = useState("");
  const [paternal, setPaternal] = useState("");
  const [maternal, setMaternal] = useState("");
  const [dueOn, setDueOn] = useState(addDays(today, 30));
  const [deposit, setDeposit] = useState("");
  const [method, setMethod] = useState<PaymentMethod>("CASH");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  const depositCents = parseMoney(deposit);
  const left = depositCents === null ? totalCents : totalCents - depositCents;

  return (
    <form
      aria-label="Separar productos"
      className="space-y-4 p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        if (!firstNames.trim()) return setProblem("Escribe los nombres del cliente.");
        if (depositCents === null || depositCents <= 0) return setProblem("Escribe el adelanto.");
        if (depositCents > totalCents) return setProblem("El adelanto no puede pasar el total.");
        setBusy(true);
        setProblem(null);
        try {
          const held = await api.createLayaway(
            businessId,
            {
              branchId,
              customer: { firstNames: firstNames.trim(), paternalSurname: paternal.trim() || undefined, maternalSurname: maternal.trim() || undefined },
              dueOn,
              lines: toSaleInput(lines, branchId, { method, tenderedCents: null, walletConfirmed: true }).lines,
              payment: { method, amountCents: depositCents },
            },
            key,
          );
          onHeld(held);
        } catch (failure) {
          if (failure instanceof ApiError && failure.code === "CASH_SESSION_REQUIRED") onNeedsRegister();
          else setProblem(errorMessage(failure));
        } finally {
          setBusy(false);
        }
      }}
    >
      <p className="flex items-baseline justify-between gap-3">
        <span className="font-semibold">
          {lines.length} {lines.length === 1 ? "producto" : "productos"}
        </span>
        <span className="font-display text-3xl font-semibold tabular">{formatMoney(totalCents)}</span>
      </p>
      <p className="text-sm text-ink-soft">Los productos dejan de estar a la venta hasta que se entreguen o se cancele el separado.</p>
      <fieldset className="space-y-3">
        <legend className="font-semibold">Cliente</legend>
        <TextField label="Nombres" value={firstNames} onChange={(event) => setFirstNames(event.target.value)} maxLength={80} autoComplete="off" />
        <div className="grid gap-3 sm:grid-cols-2">
          <TextField label="Apellido paterno (opcional)" value={paternal} onChange={(event) => setPaternal(event.target.value)} maxLength={60} autoComplete="off" />
          <TextField label="Apellido materno (opcional)" value={maternal} onChange={(event) => setMaternal(event.target.value)} maxLength={60} autoComplete="off" />
        </div>
      </fieldset>
      <TextField label="Recoger hasta" type="date" value={dueOn} min={today} max={addDays(today, 365)} onChange={(event) => setDueOn(event.target.value)} />
      <TextField label="Adelanto (S/)" inputMode="decimal" value={deposit} onChange={(event) => setDeposit(event.target.value)} placeholder="0.00" />
      <Chips legend="¿Cómo paga el adelanto?" options={PAYMENT_METHODS.map((option) => ({ value: option.id, label: option.label }))} value={method} onChange={setMethod} />
      {depositCents !== null && depositCents > 0 && left >= 0 && (
        <p className="rounded-lg bg-shelf px-3 py-2 font-semibold">Queda por pagar {formatMoney(left)}</p>
      )}
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Separando">
        Separar
      </PrimaryButton>
    </form>
  );
}
