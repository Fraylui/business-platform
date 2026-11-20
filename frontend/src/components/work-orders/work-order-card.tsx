"use client";

import { Check, MessageCircle, Minus, Plus, Printer, Search } from "lucide-react";
import { useEffect, useState } from "react";
import { Chips, FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { whatsappLink } from "@/domain/customers";
import { PAYMENT_METHODS } from "@/domain/counter";
import { formatDate } from "@/domain/inventory";
import { formatMoney, parseMoney } from "@/domain/money";
import {
  canQuote,
  METHOD_LABELS,
  nextAction,
  quoteMessage,
  readyMessage,
  STATUS_LABELS,
  stepIndex,
  STEPS,
  type ApprovalMethod,
} from "@/domain/work-orders";
import { api, errorMessage, newIdempotencyKey, type PaymentMethod, type SaleItem, type WorkOrder } from "@/lib/api";

export interface Person {
  personId: string;
  name: string;
}

interface CardProps {
  businessId: string;
  branchId: string;
  order: WorkOrder;
  tradeName: string;
  people: Person[];
  me: string;
  onChanged: (order: WorkOrder, message: string) => void;
}

type Panel = "idle" | "quote" | "ask" | "charge" | "cancel";

const dayAndTime = new Intl.DateTimeFormat("es-PE", { dateStyle: "medium", timeStyle: "short", timeZone: "America/Lima" });

/** One order, with the next step always in front and everything that happened below. */
export function WorkOrderCard({ businessId, branchId, order, tradeName, people, me, onChanged }: CardProps) {
  const [panel, setPanel] = useState<Panel>("idle");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [keys] = useState(() => ({ IN_PROGRESS: newIdempotencyKey(), READY: newIdempotencyKey() }));
  const next = nextAction(order);
  const open = next !== null;
  const pending = order.items.filter((item) => item.decision === "PENDING");
  const approved = order.items.filter((item) => item.decision === "APPROVED");
  const current = stepIndex(order.status);

  const move = async (status: "IN_PROGRESS" | "READY", message: string) => {
    setBusy(true);
    setProblem(null);
    try {
      onChanged(await api.moveWorkOrder(businessId, order.id, { status }, keys[status]), message);
    } catch (failure) {
      setProblem(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  };

  const mainButton = "flex h-14 w-full items-center justify-center gap-2 rounded-xl bg-sign px-4 font-display text-base font-semibold text-on-sign disabled:opacity-60";
  const quietButton = "inline-flex h-11 items-center gap-2 rounded-lg border border-rule-strong px-3 font-semibold";

  return (
    <div className="space-y-5 p-4">
      <header>
        <p className="font-display text-3xl leading-tight font-semibold break-words">{order.item.description}</p>
        <p className="text-ink-soft">
          {order.customerName}
          {order.phone ? ` · ${order.phone}` : ""}
          {order.item.plate ? ` · Placa ${order.item.plate}` : ""}
        </p>
      </header>

      {order.status === "CANCELLED" ? (
        <p className="rounded-xl bg-danger/10 px-4 py-3 font-semibold text-danger">Orden cancelada</p>
      ) : (
        <ol aria-label="Avance de la orden" className="grid grid-cols-5 gap-1">
          {STEPS.map((step, index) => (
            <li key={step.status} className="min-w-0 text-center">
              <span className={`block h-1.5 rounded-full ${index <= current ? "bg-stamp" : "bg-well"}`} />
              <span className={`mt-1 block truncate text-xs ${index === current ? "font-semibold text-ink" : "text-ink-soft"}`}>{step.label}</span>
            </li>
          ))}
        </ol>
      )}

      <section aria-label="Lo recibido" className="rounded-xl bg-shelf p-3 text-sm">
        <p className="font-semibold">Pide: {order.problem}</p>
        <dl className="mt-1 grid grid-cols-2 gap-x-4 gap-y-0.5 text-ink-mid">
          {order.item.brand && <Fact label="Marca" value={order.item.brand} />}
          {order.item.model && <Fact label="Modelo" value={order.item.model} />}
          {order.item.mileage != null && <Fact label="Kilometraje" value={`${order.item.mileage.toLocaleString("es-PE")} km`} />}
          {order.item.serial && <Fact label="Serie" value={order.item.serial} />}
          {order.promisedOn && <Fact label="Entregar el" value={formatDate(order.promisedOn)} />}
        </dl>
        {order.item.condition && <p className="mt-1 text-ink-mid">Llegó: {order.item.condition}</p>}
        {order.item.accessories && <p className="text-ink-mid">Dejó: {order.item.accessories}</p>}
      </section>

      <section aria-label="Presupuesto">
        <div className="flex items-baseline justify-between gap-3">
          <h3 className="font-semibold">Presupuesto</h3>
          {order.items.length > 0 && (
            <p className="text-sm text-ink-soft">
              Aprobado <span className="font-display text-base font-semibold text-ink tabular">{formatMoney(order.approvedCents)}</span>
            </p>
          )}
        </div>
        {order.items.length === 0 ? (
          <p className="py-3 text-ink-mid">Agrega los trabajos y repuestos que propones.</p>
        ) : (
          <ul className="mt-1 divide-y divide-rule text-sm">
            {order.items.map((item) => (
              <li key={item.id} className="flex items-start justify-between gap-3 py-2">
                <span className="min-w-0">
                  <span className={`block font-semibold break-words ${item.decision === "DECLINED" ? "text-ink-soft line-through" : ""}`}>
                    {item.quantity / 1000} × {item.productName}
                  </span>
                  <span className="block text-ink-soft">
                    {item.attendedByName ? `Lo hace ${item.attendedByName} · ` : ""}
                    {item.decision === "PENDING" ? (
                      <span className="font-semibold text-warn">Por aprobar</span>
                    ) : item.decision === "APPROVED" ? (
                      <span className="font-semibold text-paper-stamp">Aprobado · {METHOD_LABELS[item.approvalMethod as ApprovalMethod]}</span>
                    ) : (
                      <span>No aprobado</span>
                    )}
                  </span>
                </span>
                <span className="shrink-0 font-semibold tabular">{formatMoney(item.totalCents)}</span>
              </li>
            ))}
          </ul>
        )}
      </section>

      <FormProblem message={problem} />

      {open && panel === "idle" && (
        <div className="space-y-2">
          {next === "QUOTE" && (
            <button type="button" onClick={() => setPanel("quote")} className={mainButton}>
              Agregar trabajo o repuesto
            </button>
          )}
          {next === "ASK" && (
            <>
              <button type="button" onClick={() => setPanel("ask")} className={mainButton}>
                Registrar respuesta del cliente
              </button>
              {order.phone && (
                <a
                  href={whatsappLink(order.phone, quoteMessage(order.customerName, order.item.description, pending, tradeName))}
                  target="_blank"
                  rel="noreferrer"
                  className="flex h-12 items-center justify-center gap-2 rounded-xl border border-rule-strong font-semibold"
                >
                  <MessageCircle className="size-5" aria-hidden />
                  Enviar presupuesto por WhatsApp
                </a>
              )}
            </>
          )}
          {next === "START" && (
            <button type="button" disabled={busy} onClick={() => void move("IN_PROGRESS", "Trabajo en marcha")} className={mainButton}>
              Empezar trabajo
            </button>
          )}
          {next === "FINISH" && (
            <button type="button" disabled={busy} onClick={() => void move("READY", "Listo para entregar")} className={mainButton}>
              Marcar como listo
            </button>
          )}
          {next === "CHARGE" && (
            <>
              <button type="button" onClick={() => setPanel("charge")} className={mainButton}>
                Cobrar y entregar
              </button>
              {order.phone && (
                <a
                  href={whatsappLink(order.phone, readyMessage(order.customerName, order.item.description, order.approvedCents, tradeName))}
                  target="_blank"
                  rel="noreferrer"
                  className="flex h-12 items-center justify-center gap-2 rounded-xl border border-rule-strong font-semibold"
                >
                  <MessageCircle className="size-5" aria-hidden />
                  Avisar que está listo
                </a>
              )}
            </>
          )}
          <div className="flex flex-wrap gap-2 pt-1">
            {next !== "QUOTE" && (
              <button type="button" onClick={() => setPanel("quote")} className={quietButton}>
                <Plus className="size-4" aria-hidden />
                Agregar
              </button>
            )}
            <button type="button" onClick={() => window.print()} className={quietButton}>
              <Printer className="size-4" aria-hidden />
              Imprimir orden
            </button>
            <button type="button" onClick={() => setPanel("cancel")} className="inline-flex h-11 items-center px-3 font-semibold text-danger">
              Cancelar orden
            </button>
          </div>
        </div>
      )}

      {panel === "quote" && (
        <QuotePicker
          businessId={businessId}
          branchId={branchId}
          orderId={order.id}
          people={people}
          me={me}
          onCancel={() => setPanel("idle")}
          onAdded={(updated, name) => {
            setPanel("idle");
            onChanged(updated, `${name} agregado al presupuesto`);
          }}
        />
      )}
      {panel === "ask" && (
        <DecisionForm
          businessId={businessId}
          order={order}
          onCancel={() => setPanel("idle")}
          onSaved={(updated) => {
            setPanel("idle");
            onChanged(updated, "Respuesta del cliente guardada");
          }}
        />
      )}
      {panel === "charge" && (
        <ChargeForm
          businessId={businessId}
          orderId={order.id}
          totalCents={approved.reduce((sum, item) => sum + item.totalCents, 0)}
          onCancel={() => setPanel("idle")}
          onCharged={(updated) => {
            setPanel("idle");
            onChanged(updated, `Entregado y cobrado en la venta ${updated.saleCode}`);
          }}
        />
      )}
      {panel === "cancel" && (
        <CancelForm
          businessId={businessId}
          orderId={order.id}
          onCancel={() => setPanel("idle")}
          onCancelled={(updated) => {
            setPanel("idle");
            onChanged(updated, "Orden cancelada");
          }}
        />
      )}

      {order.status === "DELIVERED" && <p className="rounded-lg bg-stamp-wash px-3 py-2 font-semibold text-paper-stamp">Entregado y cobrado en la venta {order.saleCode}.</p>}

      <section aria-label="Historial de la orden">
        <h3 className="text-sm font-semibold text-ink-soft">Historial</h3>
        <ul className="mt-1 space-y-1 text-sm text-ink-mid">
          <li>
            {dayAndTime.format(new Date(order.receivedAt))} · Recibido{order.receivedByName ? ` por ${order.receivedByName}` : ""}
          </li>
          {order.steps.map((step) => (
            <li key={`${step.status}-${step.recordedAt}`}>
              {dayAndTime.format(new Date(step.recordedAt))} · {STATUS_LABELS[step.status]}
              {step.recordedByName ? ` por ${step.recordedByName}` : ""}
              {step.note ? ` · ${step.note}` : ""}
            </li>
          ))}
        </ul>
      </section>

      <PrintableOrder order={order} tradeName={tradeName} />
    </div>
  );
}

function Fact({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-0">
      <dt className="inline">{label}: </dt>
      <dd className="inline font-semibold break-words text-ink">{value}</dd>
    </div>
  );
}

interface PickerProps {
  businessId: string;
  branchId: string;
  orderId: string;
  people: Person[];
  me: string;
  onCancel: () => void;
  onAdded: (order: WorkOrder, name: string) => void;
}

function QuotePicker({ businessId, branchId, orderId, people, me, onCancel, onAdded }: PickerProps) {
  const [query, setQuery] = useState("");
  const [items, setItems] = useState<SaleItem[]>([]);
  const [chosen, setChosen] = useState<SaleItem | null>(null);
  const [presentationId, setPresentationId] = useState("");
  const [variantId, setVariantId] = useState("");
  const [units, setUnits] = useState(1);
  const [doer, setDoer] = useState(me);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    const timer = window.setTimeout(() => {
      api.saleCatalog(businessId, branchId, { search: query.trim() }).then(
        (page) => active && setItems(page.items.filter(canQuote)),
        () => undefined,
      );
    }, 180);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [businessId, branchId, query]);

  const choose = (item: SaleItem) => {
    setChosen(item);
    setPresentationId(item.presentations[0]?.id ?? "");
    setVariantId(item.variants.length > 1 ? "" : (item.variants[0]?.id ?? ""));
    setUnits(1);
  };

  const add = async () => {
    if (!chosen) return;
    const presentation = chosen.presentations.find((option) => option.id === presentationId);
    if (!presentation) return setProblem("Elige la presentación.");
    if (chosen.variants.length > 1 && !variantId) return setProblem("Elige la variante.");
    setBusy(true);
    setProblem(null);
    try {
      const updated = await api.quoteWorkOrder(
        businessId,
        orderId,
        [
          {
            productId: chosen.id,
            variantId: variantId || undefined,
            presentationId: presentation.id,
            quantity: units * 1000,
            seenPriceCents: presentation.priceCents,
            attendedBy: chosen.service ? doer || undefined : undefined,
          },
        ],
        newIdempotencyKey(),
      );
      onAdded(updated, chosen.name);
    } catch (failure) {
      setProblem(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  };

  if (chosen) {
    const presentation = chosen.presentations.find((option) => option.id === presentationId);
    return (
      <div role="group" aria-label="Agregar al presupuesto" className="space-y-3 rounded-xl border border-rule bg-shelf-raised shadow-lift p-4">
        <p className="font-semibold">{chosen.name}</p>
        {chosen.presentations.length > 1 && (
          <Chips
            legend="Presentación"
            options={chosen.presentations.map((option) => ({ value: option.id, label: `${option.name} · ${formatMoney(option.priceCents)}` }))}
            value={presentationId}
            onChange={setPresentationId}
          />
        )}
        {chosen.variants.length > 1 && (
          <Chips legend="Variante" options={chosen.variants.map((option) => ({ value: option.id, label: option.name }))} value={variantId} onChange={setVariantId} />
        )}
        <div className="flex items-center justify-between gap-3">
          <span className="text-sm font-semibold">Cantidad</span>
          <span className="flex items-center rounded-lg border border-rule">
            <button type="button" aria-label="Uno menos" disabled={units <= 1} onClick={() => setUnits(units - 1)} className="grid size-11 place-items-center disabled:opacity-30">
              <Minus className="size-4" aria-hidden />
            </button>
            <span className="min-w-10 text-center font-mono font-semibold tabular">{units}</span>
            <button type="button" aria-label="Uno más" onClick={() => setUnits(units + 1)} className="grid size-11 place-items-center">
              <Plus className="size-4" aria-hidden />
            </button>
          </span>
        </div>
        {chosen.service && people.length > 0 && (
          <label className="block text-sm font-semibold">
            Lo hace
            <select value={doer} onChange={(event) => setDoer(event.target.value)} className="mt-1 block h-12 w-full rounded-lg border border-rule-strong bg-shelf-raised px-3 font-normal">
              {people.map((person) => (
                <option key={person.personId} value={person.personId}>
                  {person.name}
                </option>
              ))}
            </select>
          </label>
        )}
        <p className="flex justify-between font-semibold">
          <span>Total</span>
          <span className="tabular">{formatMoney((presentation?.priceCents ?? 0) * units)}</span>
        </p>
        <FormProblem message={problem} />
        <div className="flex gap-2">
          <button type="button" disabled={busy} onClick={() => void add()} className="h-12 flex-1 rounded-xl bg-ink font-semibold text-counter disabled:opacity-60">
            {busy ? "Agregando" : "Agregar al presupuesto"}
          </button>
          <button type="button" onClick={() => setChosen(null)} className="h-12 px-3 font-semibold underline underline-offset-4">
            Volver
          </button>
        </div>
      </div>
    );
  }

  return (
    <div role="group" aria-label="Agregar al presupuesto" className="space-y-3 rounded-xl border border-rule bg-shelf-raised shadow-lift p-4">
      <label className="relative block">
        <span className="sr-only">Buscar trabajo o repuesto</span>
        <Search className="pointer-events-none absolute top-1/2 left-3 size-5 -translate-y-1/2 text-ink-soft" aria-hidden />
        <input
          autoFocus
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          placeholder="Buscar trabajo o repuesto"
          className="h-12 w-full rounded-lg border border-rule-strong bg-shelf-raised pr-3 pl-10"
        />
      </label>
      <ul className="max-h-72 divide-y divide-rule overflow-y-auto">
        {items.map((item) => (
          <li key={item.id}>
            <button type="button" onClick={() => choose(item)} className="flex min-h-12 w-full items-center justify-between gap-3 py-2 text-left hover:bg-shelf">
              <span className="min-w-0">
                <span className="block font-semibold break-words">{item.name}</span>
                <span className="block text-sm text-ink-soft">{item.service ? "Servicio" : `Quedan ${item.available / 1000}`}</span>
              </span>
              <span className="shrink-0 font-semibold tabular">{formatMoney(item.presentations[0]?.priceCents ?? 0)}</span>
            </button>
          </li>
        ))}
        {items.length === 0 && <li className="py-4 text-center text-ink-mid">No hay resultados.</li>}
      </ul>
      <button type="button" onClick={onCancel} className="h-11 w-full font-semibold underline underline-offset-4">
        Cerrar
      </button>
    </div>
  );
}

function DecisionForm({ businessId, order, onCancel, onSaved }: { businessId: string; order: WorkOrder; onCancel: () => void; onSaved: (order: WorkOrder) => void }) {
  const pending = order.items.filter((item) => item.decision === "PENDING");
  const [selected, setSelected] = useState<string[]>(pending.map((item) => item.id));
  const [decision, setDecision] = useState<"APPROVED" | "DECLINED">("APPROVED");
  const [method, setMethod] = useState<ApprovalMethod>("IN_PERSON");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  return (
    <form
      aria-label="Respuesta del cliente"
      className="space-y-3 rounded-xl border border-rule bg-shelf-raised shadow-lift p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        if (selected.length === 0) return setProblem("Marca al menos un trabajo.");
        setBusy(true);
        setProblem(null);
        try {
          onSaved(await api.decideWorkOrder(businessId, order.id, { itemIds: selected, decision, method, note: note.trim() || undefined }, key));
        } catch (failure) {
          setProblem(errorMessage(failure));
        } finally {
          setBusy(false);
        }
      }}
    >
      <fieldset>
        <legend className="text-sm font-semibold">¿Sobre qué responde?</legend>
        <ul className="mt-1 space-y-1">
          {pending.map((item) => (
            <li key={item.id}>
              <label className="flex min-h-11 items-center gap-3">
                <input
                  type="checkbox"
                  checked={selected.includes(item.id)}
                  onChange={(event) => setSelected(event.target.checked ? [...selected, item.id] : selected.filter((id) => id !== item.id))}
                  className="size-5 accent-[var(--sign)]"
                />
                <span className="min-w-0 flex-1 break-words">{item.productName}</span>
                <span className="tabular">{formatMoney(item.totalCents)}</span>
              </label>
            </li>
          ))}
        </ul>
      </fieldset>
      <Chips
        legend="El cliente"
        options={[
          { value: "APPROVED", label: "Aprobó" },
          { value: "DECLINED", label: "No aprobó" },
        ]}
        value={decision}
        onChange={setDecision}
      />
      <Chips
        legend="¿Cómo respondió?"
        options={(Object.keys(METHOD_LABELS) as ApprovalMethod[]).map((value) => ({ value, label: METHOD_LABELS[value] }))}
        value={method}
        onChange={setMethod}
      />
      <TextField label="Nota (opcional)" value={note} onChange={(event) => setNote(event.target.value)} maxLength={200} />
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        Guardar respuesta
      </PrimaryButton>
      <button type="button" onClick={onCancel} className="h-11 w-full font-semibold underline underline-offset-4">
        Volver
      </button>
    </form>
  );
}

function ChargeForm({ businessId, orderId, totalCents, onCancel, onCharged }: { businessId: string; orderId: string; totalCents: number; onCancel: () => void; onCharged: (order: WorkOrder) => void }) {
  const [method, setMethod] = useState<PaymentMethod>("CASH");
  const [tendered, setTendered] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  const tenderedCents = tendered.trim() ? parseMoney(tendered) : null;
  const change = method === "CASH" && tenderedCents !== null && tenderedCents >= totalCents ? tenderedCents - totalCents : null;
  return (
    <form
      aria-label="Cobrar y entregar"
      className="space-y-3 rounded-xl border border-rule bg-shelf-raised shadow-lift p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        if (method === "CASH" && tendered.trim() && (tenderedCents === null || tenderedCents < totalCents)) return setProblem("El monto recibido no alcanza.");
        setBusy(true);
        setProblem(null);
        try {
          onCharged(
            await api.chargeWorkOrder(
              businessId,
              orderId,
              { method, tenderedCents: method === "CASH" && tenderedCents !== null ? tenderedCents : undefined, walletConfirmed: method !== "YAPE" && method !== "PLIN" },
              key,
            ),
          );
        } catch (failure) {
          setProblem(errorMessage(failure));
        } finally {
          setBusy(false);
        }
      }}
    >
      <p className="flex items-baseline justify-between">
        <span className="font-semibold">Total aprobado</span>
        <span className="font-display text-3xl font-semibold tabular">{formatMoney(totalCents)}</span>
      </p>
      <Chips legend="¿Cómo paga?" options={PAYMENT_METHODS.map((option) => ({ value: option.id, label: option.label }))} value={method} onChange={setMethod} />
      {method === "CASH" && <TextField label="Recibido (opcional)" inputMode="decimal" value={tendered} onChange={(event) => setTendered(event.target.value)} placeholder={(totalCents / 100).toFixed(2)} />}
      {change !== null && change > 0 && <p className="rounded-lg bg-shelf px-3 py-2 font-semibold">Vuelto: {formatMoney(change)}</p>}
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Cobrando">
        <span className="inline-flex items-center gap-2">
          <Check className="size-6" aria-hidden />
          Cobrar {formatMoney(totalCents)}
        </span>
      </PrimaryButton>
      <button type="button" onClick={onCancel} className="h-11 w-full font-semibold underline underline-offset-4">
        Volver
      </button>
    </form>
  );
}

function CancelForm({ businessId, orderId, onCancel, onCancelled }: { businessId: string; orderId: string; onCancel: () => void; onCancelled: (order: WorkOrder) => void }) {
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  return (
    <form
      aria-label="Cancelar orden"
      className="space-y-3 rounded-xl border-2 border-danger p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        if (!note.trim()) return setProblem("Escribe por qué se cancela.");
        setBusy(true);
        setProblem(null);
        try {
          onCancelled(await api.moveWorkOrder(businessId, orderId, { status: "CANCELLED", note: note.trim() }, key));
        } catch (failure) {
          setProblem(errorMessage(failure));
        } finally {
          setBusy(false);
        }
      }}
    >
      <p className="text-sm text-ink-soft">No se cobra nada y la orden queda en el historial.</p>
      <TextField label="¿Por qué se cancela?" value={note} onChange={(event) => setNote(event.target.value)} maxLength={200} autoFocus />
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Cancelando">
        Cancelar orden
      </PrimaryButton>
      <button type="button" onClick={onCancel} className="h-11 w-full font-semibold underline underline-offset-4">
        Volver
      </button>
    </form>
  );
}

/** The paper the customer signs: what was received, what was quoted and what they approved. */
function PrintableOrder({ order, tradeName }: { order: WorkOrder; tradeName: string }) {
  return (
    <div className="hidden print:block">
      <div id="printable-receipt" className="bg-white p-3 font-mono text-[11px] leading-snug text-black">
        <p className="text-center text-sm font-semibold">{tradeName}</p>
        <p className="text-center">ORDEN DE TRABAJO {order.code}</p>
        <p className="text-center">{dayAndTime.format(new Date(order.receivedAt))}</p>
        <p className="mt-2">Cliente: {order.customerName}</p>
        {order.phone && <p>Celular: {order.phone}</p>}
        <p>Recibido: {order.item.description}</p>
        {order.item.plate && <p>Placa: {order.item.plate}</p>}
        {order.item.mileage != null && <p>Km: {order.item.mileage}</p>}
        {order.item.serial && <p>Serie: {order.item.serial}</p>}
        {order.item.condition && <p>Llegó: {order.item.condition}</p>}
        {order.item.accessories && <p>Dejó: {order.item.accessories}</p>}
        <p>Pide: {order.problem}</p>
        {order.promisedOn && <p>Entrega: {formatDate(order.promisedOn)}</p>}
        <p className="mt-2 border-t border-dashed border-black pt-1 font-semibold">PRESUPUESTO</p>
        {order.items.map((item) => (
          <p key={item.id} className="flex justify-between gap-2">
            <span>
              [{item.decision === "APPROVED" ? "X" : " "}] {item.quantity / 1000} {item.productName}
            </span>
            <span>{formatMoney(item.totalCents)}</span>
          </p>
        ))}
        <p className="mt-1 flex justify-between font-semibold">
          <span>Total presupuestado</span>
          <span>{formatMoney(order.quotedCents)}</span>
        </p>
        <p className="mt-6 border-t border-black pt-1 text-center">Firma del cliente: autorizo los trabajos marcados</p>
        <p className="mt-3 text-center">No es comprobante de pago</p>
      </div>
    </div>
  );
}
