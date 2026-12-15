"use client";

import { Minus, Plus, Search } from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import { Chips, FormProblem } from "@/components/inventory/controls";
import { PrintButtons } from "@/components/ui/print-buttons";
import { addDish, chargeableIds, draftTotal, selectionTotal, servedLines, type DraftDish } from "@/domain/food";
import { formatMoney } from "@/domain/money";
import { api, errorMessage, type Combo, type FoodSettings, type MyAccess, type Order, type OrderBill, type SaleItem } from "@/lib/api";

type Method = "CASH" | "YAPE" | "PLIN" | "CARD" | "TRANSFER";

const METHODS: { value: Method; label: string }[] = [
  { value: "CASH", label: "Efectivo" },
  { value: "YAPE", label: "Yape" },
  { value: "PLIN", label: "Plin" },
  { value: "CARD", label: "Tarjeta" },
  { value: "TRANSFER", label: "Transferencia" },
];

const LINE_STATE: Record<string, string> = { CHARGED: "Cobrado", VOID: "Anulado" };

function units(thousandths: number): string {
  return (thousandths / 1000).toLocaleString("es-PE", { maximumFractionDigits: 3 });
}

interface Props {
  businessId: string;
  tradeName: string;
  branchId: string;
  access: MyAccess;
  abilities: string[];
  order: Order;
  onChanged: (order: Order, message?: string) => void;
}

export function OrderSheet({ businessId, tradeName, branchId, access, abilities, order, onChanged }: Props) {
  const [draft, setDraft] = useState<DraftDish[]>([]);
  const [search, setSearch] = useState("");
  const [found, setFound] = useState<SaleItem[]>([]);
  const [choosing, setChoosing] = useState<{ item: SaleItem; combo: Combo; picked: Record<string, string> } | null>(null);
  const [settings, setSettings] = useState<FoodSettings | null>(null);
  const [mode, setMode] = useState<"order" | "charge" | "bill">("order");
  const [selected, setSelected] = useState<Set<string>>(() => new Set(chargeableIds(order.lines)));
  const [method, setMethod] = useState<Method>("CASH");
  const [bill, setBill] = useState<OrderBill | null>(null);
  const [sentRound, setSentRound] = useState<number | null>(null);
  const [voiding, setVoiding] = useState<{ lineId: string; reason: string; cooked: boolean } | null>(null);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  const canCharge = access.owner || "SALES_SELL" in access.permissions;
  const printsTicket = abilities.includes("KITCHEN_TICKET");
  const usesMenus = abilities.includes("COMBOS");
  const isEmpty = draft.length === 0 && order.lines.every((line) => line.status === "VOID");

  useEffect(() => {
    let active = true;
    api.foodSettings(businessId).then((next) => active && setSettings(next), () => undefined);
    return () => {
      active = false;
    };
  }, [businessId]);

  useEffect(() => {
    const text = search.trim();
    if (text.length < 2) return;
    let active = true;
    const id = window.setTimeout(() => {
      api.saleCatalog(businessId, branchId, { search: text }).then(
        (page) => active && setFound(page.items.filter((item) => item.availability !== "BLOCKED")),
        (reason: unknown) => active && setProblem(errorMessage(reason)),
      );
    }, 250);
    return () => {
      active = false;
      window.clearTimeout(id);
    };
  }, [businessId, branchId, search]);

  const served = useMemo(() => servedLines(order.lines), [order.lines]);
  const open = chargeableIds(order.lines);

  const pick = async (item: SaleItem) => {
    const price = item.presentations[0]?.priceCents ?? 0;
    if (usesMenus && item.service) {
      const combo = await api.combo(businessId, item.id).catch(() => null);
      if (combo && combo.groups.length > 0) {
        setChoosing({ item, combo, picked: {} });
        return;
      }
    }
    setDraft((current) => addDish(current, { productId: item.id, name: item.name, priceCents: price, note: "", choices: [], choiceNames: [] }));
    setSearch("");
    setFound([]);
  };

  const addMenu = () => {
    if (!choosing) return;
    const missing = choosing.combo.groups.find((group) => group.required && !choosing.picked[group.id]);
    if (missing) {
      setProblem(`Elige ${missing.name.toLowerCase()}.`);
      return;
    }
    const chosen = choosing.combo.groups.map((group) => choosing.picked[group.id]).filter((id): id is string => Boolean(id));
    const names = choosing.combo.groups.flatMap((group) => group.options.filter((option) => option.productId === choosing.picked[group.id]).map((option) => option.name));
    setDraft((current) =>
      addDish(current, {
        productId: choosing.item.id,
        name: choosing.item.name,
        priceCents: choosing.item.presentations[0]?.priceCents ?? 0,
        note: "",
        choices: chosen,
        choiceNames: names,
      }),
    );
    setChoosing(null);
    setSearch("");
    setFound([]);
    setProblem(null);
  };

  const run = async (work: () => Promise<void>) => {
    setBusy(true);
    setProblem(null);
    try {
      await work();
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  const send = () =>
    run(async () => {
      const next = await api.sendRound(
        businessId,
        order.id,
        draft.map((dish) => ({ productId: dish.productId, quantity: dish.quantity, note: dish.note.trim() || undefined, choices: dish.choices })),
        crypto.randomUUID(),
      );
      setDraft([]);
      setSentRound(printsTicket ? next.rounds : null);
      setSelected(new Set(chargeableIds(next.lines)));
      onChanged(next, "Pedido enviado a cocina.");
    });

  const voidLine = () =>
    run(async () => {
      if (!voiding) return;
      const next = await api.voidOrderLine(businessId, order.id, voiding.lineId, voiding.reason, voiding.cooked);
      setVoiding(null);
      onChanged(next, "Plato anulado.");
    });

  const cancelOrder = () =>
    run(async () => {
      const next = await api.cancelOrder(businessId, order.id);
      onChanged(next, order.tableName ? `Cuenta cancelada. ${order.tableName} quedó libre.` : "Pedido cancelado.");
    });

  const showBill = () =>
    run(async () => {
      setBill(await api.orderBill(businessId, order.id));
      setMode("bill");
    });

  const charge = () =>
    run(async () => {
      const whole = selected.size === open.length;
      const result = await api.chargeOrder(
        businessId,
        order.id,
        { lineIds: whole ? undefined : [...selected], payment: { method, walletConfirmed: false } },
        crypto.randomUUID(),
      );
      setSelected(new Set(chargeableIds(result.order.lines)));
      setMode("order");
      onChanged(result.order, `Venta ${result.sale.code} cobrada: ${formatMoney(result.sale.totalCents)}.`);
    });

  const lastRound = sentRound === null ? [] : order.lines.filter((line) => line.round === sentRound);

  return (
    <div className="space-y-5">
      <ul className="divide-y divide-rule-soft" aria-label="Platos de la cuenta">
        {served.length === 0 && <li className="py-3 text-ink-mid">Todavía no hay platos. Búscalos abajo.</li>}
        {served.map(({ line, choices }) => (
          <li key={line.id} className="py-2.5">
            <div className="flex items-start gap-3">
              {mode === "charge" && line.status === "OPEN" && (
                <input
                  type="checkbox"
                  aria-label={`Cobrar ${line.name}`}
                  className="mt-1 size-5"
                  checked={selected.has(line.id)}
                  disabled={settings?.splitBill === false}
                  onChange={(event) =>
                    setSelected((current) => {
                      const next = new Set(current);
                      if (event.target.checked) next.add(line.id);
                      else next.delete(line.id);
                      return next;
                    })
                  }
                />
              )}
              <div className="min-w-0 flex-1">
                <p className={`font-medium ${line.status === "VOID" ? "text-ink-faint line-through" : ""}`}>
                  {units(line.quantity)} × {line.name}
                </p>
                {choices.length > 0 && <p className="text-sm text-ink-mid">{choices.map((choice) => choice.name).join(" · ")}</p>}
                {line.note && <p className="text-sm text-ink-mid">Nota: {line.note}</p>}
                <p className="text-sm text-ink-mid">
                  {LINE_STATE[line.status] ?? (line.kitchenStatus === "READY" ? "Listo para servir" : "En cocina")} · ronda {line.round}
                </p>
              </div>
              <span className="tabular-nums">{formatMoney(line.totalCents)}</span>
            </div>
            {mode === "order" && line.status === "OPEN" && (
              <button type="button" className="mt-1 min-h-11 text-sm font-semibold text-ink-mid underline" onClick={() => setVoiding({ lineId: line.id, reason: "", cooked: false })}>
                Anular
              </button>
            )}
            {voiding?.lineId === line.id && (
              <div className="mt-2 space-y-2 rounded-xl border border-rule-strong p-3">
                <label className="block text-sm font-semibold">
                  Motivo
                  <input className="mt-1 h-11 w-full rounded-lg border border-rule-strong px-3" value={voiding.reason} maxLength={120}
                    onChange={(event) => setVoiding({ ...voiding, reason: event.target.value })} />
                </label>
                <label className="flex min-h-11 items-center gap-2 text-sm">
                  <input type="checkbox" className="size-5" checked={voiding.cooked} onChange={(event) => setVoiding({ ...voiding, cooked: event.target.checked })} />
                  Ya se cocinó
                </label>
                <div className="flex gap-2">
                  <button type="button" disabled={busy || voiding.reason.trim() === ""} onClick={() => void voidLine()} className="h-11 rounded-lg bg-ink px-4 font-semibold text-counter disabled:opacity-45">
                    Anular plato
                  </button>
                  <button type="button" onClick={() => setVoiding(null)} className="h-11 rounded-lg border border-rule-strong px-4 font-semibold">
                    Volver
                  </button>
                </div>
              </div>
            )}
          </li>
        ))}
      </ul>

      <p className="flex items-baseline justify-between border-t border-rule-strong pt-3 font-display text-lg font-semibold">
        <span>Por cobrar</span>
        <span className="tabular-nums">{formatMoney(order.openTotalCents)}</span>
      </p>

      {mode === "order" && (
        <section aria-label="Agregar platos" className="space-y-3">
          <label className="relative block">
            <span className="sr-only">Buscar plato</span>
            <Search className="pointer-events-none absolute top-3.5 left-3 size-4 text-ink-mid" aria-hidden />
            <input
              className="h-11 w-full rounded-xl border border-rule-strong pl-9 pr-3"
              placeholder="Buscar plato o bebida"
              value={search}
              onChange={(event) => {
                setSearch(event.target.value);
                if (event.target.value.trim().length < 2) setFound([]);
              }}
            />
          </label>
          {found.length > 0 && (
            <ul className="max-h-60 divide-y divide-rule-soft overflow-auto rounded-xl border border-rule-soft">
              {found.map((item) => (
                <li key={item.id}>
                  <button type="button" onClick={() => void pick(item)} className="flex min-h-12 w-full items-center justify-between gap-3 px-3 text-left hover:bg-shelf">
                    <span className="min-w-0 truncate">{item.name}</span>
                    <span className="tabular-nums text-ink-mid">{formatMoney(item.presentations[0]?.priceCents ?? 0)}</span>
                  </button>
                </li>
              ))}
            </ul>
          )}

          {choosing && (
            <div className="space-y-3 rounded-xl border border-rule-strong p-3">
              <p className="font-semibold">{choosing.item.name}</p>
              {choosing.combo.groups.map((group) => (
                <Chips
                  key={group.id}
                  legend={group.required ? group.name : `${group.name} (opcional)`}
                  value={choosing.picked[group.id] ?? ""}
                  onChange={(value) => setChoosing({ ...choosing, picked: { ...choosing.picked, [group.id]: value } })}
                  options={group.options.map((option) => ({ value: option.productId, label: option.name }))}
                />
              ))}
              <div className="flex gap-2">
                <button type="button" onClick={addMenu} className="h-11 rounded-lg bg-ink px-4 font-semibold text-counter">Agregar menú</button>
                <button type="button" onClick={() => setChoosing(null)} className="h-11 rounded-lg border border-rule-strong px-4 font-semibold">Volver</button>
              </div>
            </div>
          )}

          {draft.length > 0 && (
            <div className="space-y-2 rounded-xl bg-shelf p-3">
              {draft.map((dish) => (
                <div key={dish.key} className="space-y-1.5">
                  <div className="flex items-center gap-2">
                    <span className="min-w-0 flex-1 truncate font-medium">{dish.name}</span>
                    <button type="button" aria-label={`Uno menos de ${dish.name}`} className="grid size-11 place-items-center rounded-lg border border-rule-strong"
                      onClick={() => setDraft((current) => current.flatMap((item) => (item.key !== dish.key ? [item] : item.quantity > 1000 ? [{ ...item, quantity: item.quantity - 1000 }] : [])))}>
                      <Minus className="size-4" aria-hidden />
                    </button>
                    <span className="w-8 text-center tabular-nums">{units(dish.quantity)}</span>
                    <button type="button" aria-label={`Uno más de ${dish.name}`} className="grid size-11 place-items-center rounded-lg border border-rule-strong"
                      onClick={() => setDraft((current) => current.map((item) => (item.key === dish.key ? { ...item, quantity: item.quantity + 1000 } : item)))}>
                      <Plus className="size-4" aria-hidden />
                    </button>
                  </div>
                  {dish.choiceNames.length > 0 && <p className="text-sm text-ink-mid">{dish.choiceNames.join(" · ")}</p>}
                  <input className="h-10 w-full rounded-lg border border-rule-soft bg-counter px-3 text-sm" placeholder="Nota para cocina (sin cebolla…)" maxLength={120}
                    value={dish.note} onChange={(event) => setDraft((current) => current.map((item) => (item.key === dish.key ? { ...item, note: event.target.value } : item)))} />
                </div>
              ))}
              <button type="button" disabled={busy} onClick={() => void send()} className="h-12 w-full rounded-xl bg-sign font-semibold text-on-sign disabled:opacity-45">
                Mandar a cocina · {formatMoney(draftTotal(draft))}
              </button>
            </div>
          )}

          <div className="flex flex-wrap gap-2">
            <button type="button" disabled={busy || open.length === 0} onClick={() => void showBill()} className="h-11 rounded-lg border border-rule-strong px-4 font-semibold disabled:opacity-45">
              Precuenta
            </button>
            {isEmpty && (
              <button type="button" disabled={busy} onClick={() => void cancelOrder()} className="h-11 rounded-lg border border-rule-strong px-4 font-semibold disabled:opacity-45">
                Cancelar cuenta
              </button>
            )}
            {canCharge && (
              <button type="button" disabled={open.length === 0} onClick={() => setMode("charge")} className="h-11 rounded-lg bg-ink px-4 font-semibold text-counter disabled:opacity-45">
                Cobrar
              </button>
            )}
          </div>
        </section>
      )}

      {mode === "charge" && (
        <section aria-label="Cobrar" className="space-y-3">
          {settings?.splitBill !== false && <p className="text-sm text-ink-mid">Marca los platos que paga esta persona. Lo demás queda en la cuenta.</p>}
          <Chips legend="Cómo paga" value={method} onChange={setMethod} options={METHODS} />
          <button type="button" disabled={busy || selected.size === 0} onClick={() => void charge()} className="h-12 w-full rounded-xl bg-sign font-semibold text-on-sign disabled:opacity-45">
            Cobrar {formatMoney(selectionTotal(order.lines, selected))}
          </button>
          <button type="button" onClick={() => setMode("order")} className="h-11 w-full rounded-lg border border-rule-strong font-semibold">Volver a la cuenta</button>
        </section>
      )}

      {mode === "bill" && bill && (
        <section aria-label="Precuenta" className="space-y-3">
          <div id="order-bill" className="print-area mx-auto w-full max-w-[80mm] space-y-1 font-mono text-sm">
            <p className="text-center font-semibold">{tradeName}</p>
            <p className="text-center">{bill.tableName ?? `Para llevar N.° ${bill.takeawayNumber}`} · {bill.orderCode}</p>
            {bill.lines.map((item, index) => (
              <p key={index} className="flex justify-between gap-2">
                <span>{units(item.quantity)} {item.name}</span>
                <span>{formatMoney(item.totalCents)}</span>
              </p>
            ))}
            <p className="flex justify-between border-t border-dashed pt-1 font-semibold">
              <span>Total</span>
              <span>{formatMoney(bill.totalCents)}</span>
            </p>
            <p className="text-center">{bill.notice}</p>
          </div>
          <PrintButtons targetId="order-bill" />
          <button type="button" onClick={() => setMode("order")} className="h-11 w-full rounded-lg border border-rule-strong font-semibold">Volver a la cuenta</button>
        </section>
      )}

      {lastRound.length > 0 && (
        <section aria-label="Comanda" className="space-y-2 rounded-xl border border-rule-strong p-3">
          <div id="kitchen-ticket" className="print-area mx-auto w-full max-w-[80mm] font-mono text-sm">
            <p className="text-center font-semibold">COMANDA · {order.tableName ?? `Para llevar N.° ${order.takeawayNumber}`}</p>
            <p className="text-center">{order.code} · ronda {sentRound}</p>
            {lastRound.map((line) => (
              <p key={line.id}>
                {line.parentLineId ? "   " : ""}
                {units(line.quantity)} {line.name}
                {line.note ? ` — ${line.note}` : ""}
              </p>
            ))}
          </div>
          <PrintButtons targetId="kitchen-ticket" />
        </section>
      )}

      <FormProblem message={problem} />
    </div>
  );
}
