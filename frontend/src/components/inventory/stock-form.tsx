"use client";

import { useState, type FormEvent } from "react";
import { formatDate, formatStock, ONE_UNIT, parseSerials, toCents, toThousandths, totalCost, unitLabels } from "@/domain/inventory";
import { api, errorMessage, newIdempotencyKey, type Branch, type ProductDetail, type StockAction } from "@/lib/api";
import { Chips, controlClass, FormProblem, PrimaryButton, TextField } from "./controls";

type Direction = "in" | "out" | "count";

const REASONS: Record<Direction, { value: StockAction; label: string }[]> = {
  in: [
    { value: "PURCHASE", label: "Compra" },
    { value: "OPENING", label: "Inventario inicial" },
    { value: "ADJUSTMENT_IN", label: "Sobrante" },
  ],
  out: [
    { value: "LOSS", label: "Merma o daño" },
    { value: "EXPIRED", label: "Vencido" },
    { value: "INTERNAL_USE", label: "Consumo interno" },
    { value: "ADJUSTMENT_OUT", label: "Faltante" },
  ],
  count: [{ value: "COUNT", label: "Conteo físico" }],
};

interface StockFormProps {
  businessId: string;
  product: ProductDetail;
  branches: Branch[];
  canPurchase: boolean;
  canAdjust: boolean;
  canSeeCosts: boolean;
  onSaved: () => void;
}

export function StockForm({ businessId, product, branches, canPurchase, canAdjust, canSeeCosts, onSaved }: StockFormProps) {
  const allowed = (action: StockAction) => (action === "PURCHASE" ? canPurchase : canAdjust);
  const directions = (["in", "out", "count"] as Direction[]).filter(
    (item) => REASONS[item].some((reason) => allowed(reason.value)) && !(item === "count" && product.tracking === "SERIAL"),
  );
  const [direction, setDirection] = useState<Direction>(directions[0] ?? "in");
  const reasons = REASONS[direction].filter((reason) => allowed(reason.value));
  const [action, setAction] = useState<StockAction>(reasons[0]?.value ?? "PURCHASE");
  const [branchId, setBranchId] = useState(branches[0]?.id ?? "");
  const [variantId, setVariantId] = useState(product.variants[0]?.id ?? "");
  const [quantity, setQuantity] = useState("");
  const [unitCost, setUnitCost] = useState("");
  const [lotCode, setLotCode] = useState("");
  const [expiresOn, setExpiresOn] = useState("");
  const [chosenLot, setChosenLot] = useState("");
  const [serialText, setSerialText] = useState("");
  const [chosenSerials, setChosenSerials] = useState<string[]>([]);
  const [note, setNote] = useState("");
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [idempotencyKey] = useState(newIdempotencyKey);

  const entry = direction === "in";
  const count = direction === "count";
  const lots = product.tracking === "LOT";
  const serials = product.tracking === "SERIAL";
  const unit = unitLabels[product.unit];
  const variantStock = product.variants.find((variant) => variant.id === variantId)?.stock ?? 0;
  const variantSerials = product.serials.filter((serial) => serial.variantId === variantId);
  const needsNote = action === "ADJUSTMENT_IN" || action === "ADJUSTMENT_OUT";

  const changeDirection = (next: Direction) => {
    setDirection(next);
    setAction(REASONS[next].filter((reason) => allowed(reason.value))[0].value);
    setProblem(null);
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setProblem(null);
    const typedSerials = serials ? (entry ? parseSerials(serialText) : chosenSerials) : [];
    const amount = serials ? typedSerials.length * ONE_UNIT : toThousandths(quantity);
    if (amount === null || (amount === 0 && !count)) {
      setProblem(serials ? "Indica al menos un número de serie." : "Escribe la cantidad.");
      return;
    }
    if (lots && entry && !lotCode.trim() && !expiresOn) {
      setProblem("Escribe la fecha de vencimiento o el lote.");
      return;
    }
    if (lots && count && !chosenLot) {
      setProblem("Elige el lote que contaste.");
      return;
    }
    if (needsNote && !note.trim()) {
      setProblem("Escribe el motivo.");
      return;
    }
    const cost = entry ? toCents(unitCost) : null;
    setBusy(true);
    try {
      await api.recordStock(
        businessId,
        {
          productId: product.id,
          variantId,
          branchId,
          action,
          quantity: amount,
          totalCostCents: cost === null ? undefined : totalCost(cost, amount),
          lotCode: lots ? (entry ? lotCode.trim() || undefined : chosenLot || undefined) : undefined,
          expiresOn: lots && entry ? expiresOn || undefined : undefined,
          serials: serials ? typedSerials : undefined,
          note: note.trim() || undefined,
        },
        idempotencyKey,
      );
      onSaved();
    } catch (failure) {
      setProblem(errorMessage(failure));
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} className="space-y-5 p-5" noValidate>
      <p className="text-ink-mid">
        Hay <strong className="text-ink">{formatStock(product.stock, product.unit)}</strong> de {product.name}
      </p>

      <Chips
        legend="¿Qué pasó?"
        value={direction}
        onChange={changeDirection}
        options={directions.map((item) => ({ value: item, label: item === "in" ? "Entró" : item === "out" ? "Salió" : "Lo conté" }))}
      />
      {reasons.length > 1 && <Chips legend="Motivo" value={action} onChange={setAction} options={reasons} />}

      {branches.length > 1 && (
        <div>
          <label htmlFor="stock-branch" className="block text-sm font-semibold">
            Sucursal
          </label>
          <select id="stock-branch" value={branchId} onChange={(event) => setBranchId(event.target.value)} className={`mt-1 ${controlClass}`}>
            {branches.map((branch) => (
              <option key={branch.id} value={branch.id}>
                {branch.name}
              </option>
            ))}
          </select>
        </div>
      )}

      {product.variants.length > 1 && (
        <Chips
          legend="Variante"
          value={variantId}
          onChange={(next) => {
            setVariantId(next);
            setChosenSerials([]);
          }}
          options={product.variants.map((variant) => ({ value: variant.id, label: `${variant.name} · ${formatStock(variant.stock, product.unit)}` }))}
        />
      )}

      {serials && entry && (
        <div>
          <label htmlFor="stock-serials" className="block text-sm font-semibold">
            {product.serialKind === "IMEI" ? "IMEI, uno por línea" : "Números de serie, uno por línea"}
          </label>
          <textarea
            id="stock-serials"
            value={serialText}
            onChange={(event) => setSerialText(event.target.value)}
            rows={4}
            className="mt-1 w-full rounded-lg border border-rule-strong bg-shelf-raised px-3 py-2 font-mono text-sm outline-none focus:border-ink"
          />
          <p className="mt-1 text-sm text-ink-soft">{parseSerials(serialText).length} por registrar</p>
        </div>
      )}

      {serials && !entry && (
        <fieldset>
          <legend className="text-sm font-semibold">¿Cuál salió?</legend>
          {variantSerials.length === 0 && <p className="mt-1 text-ink-soft">No hay unidades disponibles.</p>}
          <div className="mt-1 divide-y divide-rule-soft rounded-lg border border-rule empty:hidden">
            {variantSerials.map((serial) => (
              <label key={serial.id} className="flex min-h-12 cursor-pointer items-center gap-3 px-3 font-mono text-sm">
                <input
                  type="checkbox"
                  className="size-5 accent-[var(--sign)]"
                  checked={chosenSerials.includes(serial.serial)}
                  onChange={(event) =>
                    setChosenSerials((current) => (event.target.checked ? [...current, serial.serial] : current.filter((item) => item !== serial.serial)))
                  }
                />
                {serial.serial}
              </label>
            ))}
          </div>
        </fieldset>
      )}

      {!serials && (
        <TextField
          label={count ? `Cantidad que contaste (${unit.short})` : `Cantidad (${unit.short})`}
          value={quantity}
          onChange={(event) => setQuantity(event.target.value)}
          inputMode="decimal"
          placeholder="0"
          hint={count && !lots ? `El sistema tiene ${formatStock(variantStock, product.unit)}` : undefined}
        />
      )}

      {lots && entry && (
        <div className="grid gap-3 sm:grid-cols-2">
          <TextField label="Vence el" type="date" value={expiresOn} onChange={(event) => setExpiresOn(event.target.value)} />
          <TextField label="Lote (opcional)" value={lotCode} onChange={(event) => setLotCode(event.target.value)} maxLength={60} autoComplete="off" />
        </div>
      )}

      {lots && !entry && (
        <div>
          <label htmlFor="stock-lot" className="block text-sm font-semibold">
            Lote
          </label>
          <select id="stock-lot" value={chosenLot} onChange={(event) => setChosenLot(event.target.value)} className={`mt-1 ${controlClass}`}>
            <option value="">{count ? "Elige el lote" : "El que vence primero"}</option>
            {product.lots.map((lot) => (
              <option key={lot.id} value={lot.code}>
                {lot.code}
                {lot.expiresOn ? ` · vence ${formatDate(lot.expiresOn)}` : ""} · {formatStock(lot.quantity, product.unit)}
              </option>
            ))}
          </select>
        </div>
      )}

      {entry && canSeeCosts && (
        <TextField
          label={`Te costó cada ${unit.name.toLowerCase()} (S/, opcional)`}
          value={unitCost}
          onChange={(event) => setUnitCost(event.target.value)}
          inputMode="decimal"
          placeholder="0.00"
        />
      )}

      <TextField label={needsNote ? "Motivo" : "Nota (opcional)"} value={note} onChange={(event) => setNote(event.target.value)} maxLength={200} autoComplete="off" />

      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Registrando">
        Registrar
      </PrimaryButton>
    </form>
  );
}
