"use client";

import { Search, X } from "lucide-react";
import { useEffect, useState } from "react";
import { FormProblem, controlClass } from "@/components/inventory/controls";
import { canSendAndReceive, parseQuantity, units } from "@/domain/transfers";
import { api, errorMessage, newIdempotencyKey, type Branch, type MyAccess, type ProductDetail, type Transfer } from "@/lib/api";

interface Line {
  key: string;
  product: ProductDetail;
  variantId: string;
  presentationId: string;
  quantity: string;
  serials: string[];
}

interface TransferFormProps {
  businessId: string;
  access: MyAccess;
  branches: Branch[];
  onSent: (transfer: Transfer) => void;
}

/** Pick the two branches and what travels. The goods leave the origin when sent; "Enviado y recibido" also brings them in. */
export function TransferForm({ businessId, access, branches, onSent }: TransferFormProps) {
  const mine = branches.filter((branch) => access.owner || access.allBranches || access.permissions.STOCK_TRANSFER === "ALL" || access.branchIds.includes(branch.id));
  const [fromId, setFromId] = useState(mine[0]?.id ?? "");
  const [toId, setToId] = useState(branches.find((branch) => branch.id !== (mine[0]?.id ?? ""))?.id ?? "");
  const [lines, setLines] = useState<Line[]>([]);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);

  const problem =
    fromId === toId
      ? "Elige otra sucursal de destino."
      : lines.length === 0
        ? "Agrega al menos un producto."
        : lines.find((line) => (line.product.tracking === "SERIAL" ? line.serials.length === 0 : (parseQuantity(line.quantity) ?? 0) <= 0))
          ? "Revisa las cantidades."
          : null;

  const send = async (receiveNow: boolean) => {
    if (problem) return;
    setBusy(true);
    setFailure(null);
    try {
      const sent = await api.sendTransfer(
        businessId,
        {
          fromBranchId: fromId,
          toBranchId: toId,
          note: note.trim() || undefined,
          receiveNow,
          lines: lines.map((line) => ({
            productId: line.product.id,
            variantId: line.variantId,
            presentationId: line.presentationId,
            quantity: line.product.tracking === "SERIAL" ? line.serials.length * 1000 : (parseQuantity(line.quantity) ?? 0),
            serials: line.product.tracking === "SERIAL" ? line.serials : undefined,
          })),
        },
        key,
      );
      onSent(sent);
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  const change = (lineKey: string, patch: Partial<Line>) => setLines(lines.map((line) => (line.key === lineKey ? { ...line, ...patch } : line)));

  return (
    <div className="space-y-4 px-5 py-4">
      <div className="grid grid-cols-2 gap-3">
        <label className="block text-sm font-semibold">
          Desde
          <select
            value={fromId}
            onChange={(event) => {
              setFromId(event.target.value);
              setLines([]);
            }}
            className={`${controlClass} mt-1`}
          >
            {mine.map((branch) => (
              <option key={branch.id} value={branch.id}>
                {branch.name}
              </option>
            ))}
          </select>
        </label>
        <label className="block text-sm font-semibold">
          Hacia
          <select value={toId} onChange={(event) => setToId(event.target.value)} className={`${controlClass} mt-1`}>
            {branches
              .filter((branch) => branch.id !== fromId)
              .map((branch) => (
                <option key={branch.id} value={branch.id}>
                  {branch.name}
                </option>
              ))}
          </select>
        </label>
      </div>

      <ProductFinder
        businessId={businessId}
        fromId={fromId}
        onPick={(product) =>
          setLines((current) => [
            ...current,
            { key: `${product.id}-${Date.now()}`, product, variantId: product.variants[0].id, presentationId: product.presentations[0].id, quantity: "1", serials: [] },
          ])
        }
      />

      {lines.length > 0 && (
        <ul className="divide-y divide-rule border-y border-rule">
          {lines.map((line) => {
            const variant = line.product.variants.find((item) => item.id === line.variantId);
            const available = line.product.serials.filter((serial) => serial.variantId === line.variantId);
            return (
              <li key={line.key} className="space-y-2 py-3">
                <div className="flex items-start justify-between gap-3">
                  <span className="min-w-0">
                    <span className="block font-medium break-words">{line.product.name}</span>
                    <span className="block text-sm text-ink-soft">Hay {units(variant?.stock ?? line.product.stock)} aquí</span>
                  </span>
                  <button
                    type="button"
                    onClick={() => setLines(lines.filter((item) => item.key !== line.key))}
                    aria-label={`Quitar ${line.product.name}`}
                    className="grid size-11 shrink-0 place-items-center rounded-lg text-ink-soft hover:bg-shelf hover:text-ink"
                  >
                    <X className="size-4" aria-hidden />
                  </button>
                </div>
                <div className="flex flex-wrap gap-2">
                  {line.product.variants.length > 1 && (
                    <select
                      value={line.variantId}
                      aria-label={`Variante de ${line.product.name}`}
                      onChange={(event) => change(line.key, { variantId: event.target.value, serials: [] })}
                      className={`${controlClass} h-11 max-w-44`}
                    >
                      {line.product.variants.map((item) => (
                        <option key={item.id} value={item.id}>
                          {item.name}
                        </option>
                      ))}
                    </select>
                  )}
                  {line.product.tracking !== "SERIAL" && (
                    <>
                      {line.product.presentations.length > 1 && (
                        <select
                          value={line.presentationId}
                          aria-label={`Presentación de ${line.product.name}`}
                          onChange={(event) => change(line.key, { presentationId: event.target.value })}
                          className={`${controlClass} h-11 max-w-40`}
                        >
                          {line.product.presentations.map((item) => (
                            <option key={item.id} value={item.id}>
                              {item.name}
                            </option>
                          ))}
                        </select>
                      )}
                      <input
                        inputMode="decimal"
                        value={line.quantity}
                        aria-label={`Cantidad de ${line.product.name}`}
                        onChange={(event) => change(line.key, { quantity: event.target.value.replace(/[^\d.,]/g, "") })}
                        className={`${controlClass} h-11 max-w-24 text-right tabular`}
                      />
                    </>
                  )}
                </div>
                {line.product.tracking === "SERIAL" && (
                  <fieldset>
                    <legend className="text-sm text-ink-soft">Elige las series que envías</legend>
                    <div className="mt-1 flex flex-wrap gap-2">
                      {available.length === 0 && <span className="text-sm text-ink-mid">No hay unidades aquí.</span>}
                      {available.map((serial) => {
                        const on = line.serials.includes(serial.serial);
                        return (
                          <button
                            key={serial.id}
                            type="button"
                            aria-pressed={on}
                            onClick={() => change(line.key, { serials: on ? line.serials.filter((item) => item !== serial.serial) : [...line.serials, serial.serial] })}
                            className={`h-11 rounded-lg border px-3 font-mono text-sm ${on ? "border-ink bg-ink text-counter" : "border-rule-strong hover:border-ink"}`}
                          >
                            {serial.serial}
                          </button>
                        );
                      })}
                    </div>
                  </fieldset>
                )}
              </li>
            );
          })}
        </ul>
      )}

      <label className="block text-sm font-semibold">
        Nota (opcional)
        <input
          value={note}
          maxLength={200}
          placeholder="Quién lo lleva o en qué vehículo"
          onChange={(event) => setNote(event.target.value)}
          className={`${controlClass} mt-1`}
        />
      </label>

      {lines.length > 0 && problem && <p className="text-sm font-semibold text-danger">{problem}</p>}
      <FormProblem message={failure} />
      <div className="grid gap-2">
        <button
          type="button"
          disabled={busy || problem !== null}
          onClick={() => void send(false)}
          className="h-[52px] rounded-xl bg-sign text-lg font-semibold text-on-sign disabled:opacity-50"
        >
          {busy ? "Enviando…" : "Enviar"}
        </button>
        {canSendAndReceive(access, fromId, toId) && (
          <button
            type="button"
            disabled={busy || problem !== null}
            onClick={() => void send(true)}
            className="h-12 rounded-xl border border-rule-strong font-semibold hover:border-ink disabled:opacity-50"
          >
            Enviado y recibido
          </button>
        )}
      </div>
    </div>
  );
}

/** Finds a product by name, with its stock, presentations and serials at the origin branch. */
function ProductFinder({ businessId, fromId, onPick }: { businessId: string; fromId: string; onPick: (product: ProductDetail) => void }) {
  const [typed, setTyped] = useState("");
  const [found, setFound] = useState<{ id: string; name: string }[]>([]);
  const text = typed.trim();

  useEffect(() => {
    if (text.length < 2) return;
    let active = true;
    const timer = window.setTimeout(() => {
      api.products(businessId, { search: text }).then(
        (page) => active && setFound(page.items.filter((item) => item.kind === "PRODUCT").slice(0, 6).map((item) => ({ id: item.id, name: item.name }))),
        () => active && setFound([]),
      );
    }, 180);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [businessId, text]);

  const pick = async (id: string) => {
    try {
      onPick(await api.product(businessId, id, fromId));
      setTyped("");
      setFound([]);
    } catch {
      setFound([]);
    }
  };

  return (
    <div>
      <div className="relative">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-soft" aria-hidden />
        <input
          type="search"
          value={typed}
          onChange={(event) => setTyped(event.target.value)}
          aria-label="Buscar producto para el traspaso"
          placeholder="Agregar producto"
          autoComplete="off"
          className={`${controlClass} pl-9`}
        />
      </div>
      {text.length >= 2 && found.length > 0 && (
        <ul className="mt-1 divide-y divide-rule rounded-xl border border-rule bg-shelf-raised shadow-lift">
          {found.map((product) => (
            <li key={product.id}>
              <button type="button" onClick={() => void pick(product.id)} className="block min-h-11 w-full px-3 py-2 text-left hover:bg-shelf">
                {product.name}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
