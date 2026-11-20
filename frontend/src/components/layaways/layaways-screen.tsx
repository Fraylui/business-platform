"use client";

import { LoaderCircle } from "lucide-react";
import Link from "next/link";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { BranchPicker, PageHeader } from "@/components/ui/page";
import { Chips, FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { Sheet } from "@/components/sheet";
import { methodLabel, PAYMENT_METHODS } from "@/domain/counter";
import { formatDate, todayInPeru } from "@/domain/inventory";
import { layawayDue, mainMethod, paidShare } from "@/domain/layaways";
import { formatMoney, parseMoney } from "@/domain/money";
import { api, errorMessage, newIdempotencyKey, type Branch, type Layaway, type LayawayRow, type MyAccess, type PaymentMethod, type Permission } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";

const STATUS_LABELS: Record<LayawayRow["status"], string> = { OPEN: "Separado", DELIVERED: "Entregado", CANCELLED: "Cancelado" };
const dayAndTime = new Intl.DateTimeFormat("es-PE", { dateStyle: "medium", timeStyle: "short", timeZone: "America/Lima" });

export function LayawaysScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Layaways key={business.id} businessId={business.id} />}
    </div>
  );
}

function Layaways({ businessId }: { businessId: string }) {
  const [place, setPlace] = useState<{ access: MyAccess; branches: Branch[] } | null>(null);
  const [branchId, setBranchId] = useState<string | null>(null);
  const [rows, setRows] = useState<{ key: string; list: LayawayRow[] } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  const [opened, setOpened] = useState<Layaway | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId)]).then(
      ([access, branches]) => {
        if (!active) return;
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        setPlace({ access, branches: allowed });
        setBranchId((allowed.find((branch) => branch.main) ?? allowed[0])?.id ?? null);
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const key = `${branchId}|${revision}`;
  useEffect(() => {
    if (!branchId) return;
    let active = true;
    api.layaways(businessId, branchId).then(
      (list) => {
        if (active) setRows({ key, list });
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, key]);

  useEffect(() => {
    if (!notice) return;
    const id = window.setTimeout(() => setNotice(null), 3200);
    return () => window.clearTimeout(id);
  }, [notice]);

  if (failure && !rows) return <main className="mx-auto max-w-3xl px-4 py-8"><FormProblem message={failure} /></main>;
  if (!place) return <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;
  const can = (permission: Permission) => place.access.owner || permission in place.access.permissions;
  const shown = rows?.key === key ? rows.list : null;
  const today = todayInPeru();
  const open = shown?.filter((row) => row.status === "OPEN") ?? [];
  const closed = shown?.filter((row) => row.status !== "OPEN") ?? [];
  const owed = open.reduce((sum, row) => sum + row.totalCents - row.paidCents, 0);

  const show = async (id: string) => {
    try {
      setOpened(await api.layaway(businessId, id));
    } catch (reason) {
      setNotice(errorMessage(reason));
    }
  };

  return (
    <main className="mx-auto w-full max-w-5xl px-4 py-6 sm:px-10 sm:py-10">
      <PageHeader area="Operación" title="Separados" lead="Lo que tus clientes apartan y van pagando por partes.">
        {place && <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />}
      </PageHeader>

      {notice && (
        <p role="status" className="mt-4 rounded-lg bg-stamp-wash px-3 py-2 text-sm font-medium text-stamp">
          {notice}
        </p>
      )}

      {!shown ? (
        <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />
      ) : shown.length === 0 ? (
        <div className="py-12 text-center">
          <p className="font-semibold">Aún no hay separados</p>
          <p className="mx-auto mt-1 max-w-sm text-ink-mid">
            Para separar, agrega los productos en{" "}
            <Link href="/" className="font-semibold underline underline-offset-4">
              Vender
            </Link>{" "}
            y elige “Separar” en lugar de cobrar.
          </p>
        </div>
      ) : (
        <>
          <section aria-label="Separados abiertos" className="mt-4">
            <div className="mt-4 flex flex-wrap items-end justify-between gap-x-10 gap-y-3 border-y border-rule py-6">
              <div>
                <p className="text-sm text-ink-soft">Por cobrar</p>
                <p className="mt-1 font-display text-[2.5rem] leading-none font-semibold">{formatMoney(owed)}</p>
              </div>
              <span className="font-mono text-sm text-ink-soft">{open.length === 1 ? "1 separado abierto" : `${open.length} separados abiertos`}</span>
            </div>
            {open.length === 0 ? (
              <p className="py-6 text-center text-ink-mid">No hay separados por entregar.</p>
            ) : (
              <List rows={open} today={today} onOpen={(id) => void show(id)} />
            )}
          </section>
          {closed.length > 0 && (
            <section aria-label="Separados cerrados" className="mt-8">
              <h2 className="font-display text-[15px] font-semibold text-ink">Entregados y cancelados</h2>
              <List rows={closed} today={today} onOpen={(id) => void show(id)} />
            </section>
          )}
        </>
      )}

      <Sheet open={opened !== null} title={opened ? `Separado ${opened.code}` : "Separado"} onClose={() => setOpened(null)}>
        {opened && (
          <LayawayCard
            key={`${opened.id}-${opened.payments.length}-${opened.status}`}
            businessId={businessId}
            layaway={opened}
            today={today}
            canCancel={can("SALES_VOID")}
            onChanged={(next, message) => {
              setOpened(next);
              setNotice(message);
              setRevision((value) => value + 1);
            }}
          />
        )}
      </Sheet>
    </main>
  );
}

function List({ rows, today, onOpen }: { rows: LayawayRow[]; today: string; onOpen: (id: string) => void }) {
  return (
    <ul className="divide-y divide-rule-soft">
      {rows.map((row) => {
        const open = row.status === "OPEN";
        const share = row.totalCents > 0 ? Math.round((row.paidCents / row.totalCents) * 100) : 0;
        const state = open ? (row.totalCents === row.paidCents ? "Pagado, por entregar" : layawayDue(today, row.dueOn)) : STATUS_LABELS[row.status];
        return (
          <li key={row.id}>
            <button
              type="button"
              onClick={() => onOpen(row.id)}
              className="grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-6 py-3.5 text-left transition-colors hover:bg-shelf sm:-mx-3 sm:px-3"
            >
              <span className="min-w-0">
                <span className="block truncate font-medium">{row.customerName}</span>
                <span className="block truncate text-[13px] text-ink-soft">
                  <span className="font-mono">{row.code}</span> · {row.firstProductName}
                  {row.lineCount > 1 ? ` y ${row.lineCount - 1} más` : ""}
                </span>
                {open && (
                  <span className="mt-2 flex max-w-sm items-center gap-2.5" aria-label={`Pagó ${share} %`}>
                    <span className="block h-1.5 flex-1 overflow-hidden rounded-full bg-stamp-wash">
                      <span className="block h-full rounded-full bg-stamp transition-[width] duration-500" style={{ width: `${share}%` }} />
                    </span>
                    <span className="font-mono text-[11px] text-ink-soft tabular">{share} %</span>
                  </span>
                )}
              </span>
              <span className="text-right">
                <span className="block font-mono text-[15px] font-semibold tabular">{open ? formatMoney(row.totalCents - row.paidCents) : formatMoney(row.totalCents)}</span>
                <span
                  className={`mt-1 inline-flex h-5 items-center rounded-full px-2 text-xs font-medium ${
                    row.overdue ? "bg-danger/10 text-danger" : open && row.totalCents === row.paidCents ? "bg-stamp-wash text-stamp" : "bg-well text-ink-mid"
                  }`}
                >
                  {state}
                </span>
              </span>
            </button>
          </li>
        );
      })}
    </ul>
  );
}

interface CardProps {
  businessId: string;
  layaway: Layaway;
  today: string;
  canCancel: boolean;
  onChanged: (layaway: Layaway, message: string) => void;
}

function LayawayCard({ businessId, layaway, today, canCancel, onChanged }: CardProps) {
  const [mode, setMode] = useState<"idle" | "pay" | "cancel">("idle");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  const isOpen = layaway.status === "OPEN";
  const paid = layaway.balanceCents === 0;

  const deliver = async () => {
    setBusy(true);
    setProblem(null);
    try {
      const next = await api.deliverLayaway(businessId, layaway.id, key);
      onChanged(next, `Entregado. Venta ${next.saleCode} registrada.`);
    } catch (failure) {
      setProblem(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-4 p-4">
      <div>
        <p className="font-display text-3xl leading-tight font-semibold">{layaway.customerName}</p>
        <p className={`text-sm ${layaway.overdue ? "font-semibold text-danger" : "text-ink-soft"}`}>
          {isOpen ? `${layawayDue(today, layaway.dueOn)} · ${formatDate(layaway.dueOn)}` : STATUS_LABELS[layaway.status]}
        </p>
      </div>

      <section aria-label="Pagos del separado" className="rounded-xl bg-shelf p-3">
        <div className="flex justify-between gap-3 font-semibold">
          <span>Pagado {formatMoney(layaway.paidCents)}</span>
          <span>de {formatMoney(layaway.totalCents)}</span>
        </div>
        <div className="mt-2 h-2.5 overflow-hidden rounded-full bg-well" role="progressbar" aria-valuenow={paidShare(layaway.totalCents, layaway.paidCents)} aria-valuemin={0} aria-valuemax={100} aria-label="Pagado">
          <div className="h-full rounded-full bg-stamp" style={{ width: `${paidShare(layaway.totalCents, layaway.paidCents)}%` }} />
        </div>
        {isOpen && <p className="mt-2 font-display text-2xl font-semibold tabular">{paid ? "Pagado completo" : `Falta ${formatMoney(layaway.balanceCents)}`}</p>}
      </section>

      <section aria-label="Productos separados">
        <h3 className="font-semibold">Productos</h3>
        <ul className="mt-1 divide-y divide-rule text-sm">
          {layaway.lines.map((line) => (
            <li key={line.id} className="flex justify-between gap-3 py-2">
              <span className="min-w-0">
                <span className="block font-semibold break-words">
                  {line.quantity / 1000} × {line.productName}
                  {line.variantName !== "Única" ? ` · ${line.variantName}` : ""}
                </span>
                <span className="block text-ink-soft">
                  {line.presentationName}
                  {line.serials.length > 0 ? ` · ${line.serials.join(", ")}` : ""}
                </span>
              </span>
              <span className="shrink-0 tabular">{formatMoney(line.totalCents)}</span>
            </li>
          ))}
        </ul>
      </section>

      <section aria-label="Abonos">
        <h3 className="font-semibold">Abonos</h3>
        <ul className="mt-1 divide-y divide-rule text-sm">
          {layaway.payments.map((payment) => (
            <li key={payment.id} className="flex justify-between gap-3 py-2">
              <span className="min-w-0 text-ink-soft">
                {dayAndTime.format(new Date(payment.recordedAt))} · {methodLabel(payment.method)}
                {payment.recordedByName ? ` · ${payment.recordedByName}` : ""}
              </span>
              <span className="shrink-0 font-semibold tabular">{formatMoney(payment.amountCents)}</span>
            </li>
          ))}
        </ul>
      </section>

      {!isOpen && (
        <p className="rounded-lg bg-shelf px-3 py-2 text-sm">
          {layaway.status === "DELIVERED"
            ? `Entregado como venta ${layaway.saleCode}.`
            : `Cancelado: ${layaway.reason}. ${layaway.refundCents > 0 ? `Se devolvió ${formatMoney(layaway.refundCents)} por ${methodLabel(layaway.refundMethod as PaymentMethod)}.` : "No se devolvió dinero."}`}
          {layaway.closedAt ? ` ${dayAndTime.format(new Date(layaway.closedAt))}` : ""}
          {layaway.closedByName ? ` · ${layaway.closedByName}` : ""}
        </p>
      )}

      <FormProblem message={problem} />

      {isOpen && mode === "idle" && (
        <div className="flex flex-wrap gap-2">
          {paid ? (
            <button
              type="button"
              disabled={busy}
              onClick={() => void deliver()}
              className="h-14 flex-1 rounded-xl bg-sign px-5 font-display text-base font-semibold text-on-sign disabled:opacity-60"
            >
              {busy ? "Entregando" : "Entregar"}
            </button>
          ) : (
            <button type="button" onClick={() => setMode("pay")} className="h-12 flex-1 rounded-xl bg-ink px-4 font-semibold text-counter">
              Registrar abono
            </button>
          )}
          {canCancel && (
            <button type="button" onClick={() => setMode("cancel")} className="h-12 rounded-xl border border-danger px-4 font-semibold text-danger">
              Cancelar separado
            </button>
          )}
        </div>
      )}

      {mode === "pay" && <PayForm businessId={businessId} layaway={layaway} onCancel={() => setMode("idle")} onDone={onChanged} />}
      {mode === "cancel" && <CancelForm businessId={businessId} layaway={layaway} onCancel={() => setMode("idle")} onDone={onChanged} />}
    </div>
  );
}

interface FormProps {
  businessId: string;
  layaway: Layaway;
  onCancel: () => void;
  onDone: (layaway: Layaway, message: string) => void;
}

function PayForm({ businessId, layaway, onCancel, onDone }: FormProps) {
  const [amount, setAmount] = useState("");
  const [method, setMethod] = useState<PaymentMethod>("CASH");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);

  return (
    <form
      aria-label="Registrar abono"
      className="space-y-3 rounded-xl border border-rule bg-shelf-raised shadow-lift p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        const cents = parseMoney(amount);
        if (cents === null || cents <= 0) return setProblem("Escribe el monto del abono.");
        if (cents > layaway.balanceCents) return setProblem(`El abono no puede pasar ${formatMoney(layaway.balanceCents)}.`);
        setBusy(true);
        setProblem(null);
        try {
          const next = await api.payLayaway(businessId, layaway.id, { method, amountCents: cents }, key);
          onDone(next, next.balanceCents === 0 ? "Pagado completo. Ya se puede entregar." : `Abono registrado. Falta ${formatMoney(next.balanceCents)}.`);
        } catch (failure) {
          setProblem(errorMessage(failure));
        } finally {
          setBusy(false);
        }
      }}
    >
      <div className="flex items-end gap-2">
        <div className="min-w-0 flex-1">
          <TextField label="Monto (S/)" inputMode="decimal" value={amount} onChange={(event) => setAmount(event.target.value)} placeholder="0.00" autoFocus />
        </div>
        <button
          type="button"
          onClick={() => setAmount((layaway.balanceCents / 100).toFixed(2))}
          className="h-12 shrink-0 rounded-lg border border-rule-strong px-3 font-semibold"
        >
          Todo
        </button>
      </div>
      <Chips legend="¿Cómo paga?" options={PAYMENT_METHODS.map((option) => ({ value: option.id, label: option.label }))} value={method} onChange={setMethod} />
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        Registrar abono
      </PrimaryButton>
      <button type="button" onClick={onCancel} className="h-11 w-full font-semibold underline underline-offset-4">
        Volver
      </button>
    </form>
  );
}

function CancelForm({ businessId, layaway, onCancel, onDone }: FormProps) {
  const [reason, setReason] = useState("");
  const [refund, setRefund] = useState((layaway.paidCents / 100).toFixed(2));
  const [method, setMethod] = useState<PaymentMethod>(mainMethod(layaway.payments) ?? "CASH");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  const refundCents = parseMoney(refund);

  return (
    <form
      aria-label="Cancelar separado"
      className="space-y-3 rounded-xl border-2 border-danger p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        if (!reason.trim()) return setProblem("Escribe por qué se cancela.");
        if (refundCents === null || refundCents > layaway.paidCents) return setProblem(`Lo devuelto puede ser hasta ${formatMoney(layaway.paidCents)}.`);
        setBusy(true);
        setProblem(null);
        try {
          const next = await api.cancelLayaway(
            businessId,
            layaway.id,
            { reason: reason.trim(), refundCents, refundMethod: refundCents > 0 ? method : undefined },
            key,
          );
          onDone(next, "Separado cancelado. Los productos volvieron al estante.");
        } catch (failure) {
          setProblem(errorMessage(failure));
        } finally {
          setBusy(false);
        }
      }}
    >
      <p className="text-sm text-ink-soft">Los productos vuelven al estante. Lo pagado se devuelve completo, salvo que acuerden otra cosa.</p>
      <TextField label="¿Por qué se cancela?" value={reason} onChange={(event) => setReason(event.target.value)} maxLength={200} autoFocus />
      <TextField label="Se devuelve (S/)" inputMode="decimal" value={refund} onChange={(event) => setRefund(event.target.value)} />
      {refundCents !== null && refundCents > 0 && (
        <Chips legend="¿Cómo se devuelve?" options={PAYMENT_METHODS.map((option) => ({ value: option.id, label: option.label }))} value={method} onChange={setMethod} />
      )}
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Cancelando">
        Cancelar separado
      </PrimaryButton>
      <button type="button" onClick={onCancel} className="h-11 w-full font-semibold underline underline-offset-4">
        Volver
      </button>
    </form>
  );
}
