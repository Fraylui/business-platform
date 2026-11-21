"use client";

import { ArrowLeft, Check, Search } from "lucide-react";
import Link from "next/link";
import { useEffect, useState, type FormEvent } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem, TextField, controlClass } from "@/components/inventory/controls";
import { BranchPicker, Empty, Loading, Notice, Page, PageHeader, Section, Unavailable } from "@/components/ui/page";
import { formatStock, thousandthsToText, toThousandths, unitLabels, type StockUnit } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import { countProgress, forReview, itemsToCount, type CountItem } from "@/domain/stock-count";
import { ApiError, api, errorMessage, type Branch, type MyAccess, type Permission, type StockCount } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";

export function StockCountScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Counting key={business.id} businessId={business.id} />}
    </div>
  );
}

function Counting({ businessId }: { businessId: string }) {
  const [place, setPlace] = useState<{ access: MyAccess; branches: Branch[] } | null>(null);
  const [branchId, setBranchId] = useState<string | null>(null);
  const [count, setCount] = useState<{ branchId: string; value: StockCount | null } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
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
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const can = (permission: Permission) => Boolean(place && (place.access.owner || permission in place.access.permissions));
  const manager = can("STOCK_ADJUST");
  const allowed = manager || can("SALES_SELL");

  useEffect(() => {
    if (!branchId || !allowed) return;
    let active = true;
    api.openStockCount(businessId, branchId).then(
      (value) => active && setCount({ branchId, value: value ?? null }),
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, allowed]);

  useEffect(() => {
    if (!notice) return;
    const timer = window.setTimeout(() => setNotice(null), 3200);
    return () => window.clearTimeout(timer);
  }, [notice]);

  if (failure && !count) return <Page><FormProblem message={failure} /></Page>;
  if (!place) return <Page><Loading /></Page>;
  if (!allowed) return <Unavailable title="Toma de inventario" detail="Tu rol no cuenta mercadería en este local." />;

  const current = count?.branchId === branchId ? count.value : undefined;
  return (
    <Page measure="reading">
      <Link href="/productos" className="inline-flex h-10 items-center gap-1.5 text-sm font-medium text-ink-soft hover:text-ink">
        <ArrowLeft className="size-4" aria-hidden />
        Productos
      </Link>
      <PageHeader
        area="Catálogo"
        title={current ? current.name : "Toma de inventario"}
        lead={current ? countProgress(current.lines.length, current.pendingTotal) : "Cuenta lo que hay en el estante. Lo que se venda mientras cuentas no se toma como pérdida."}
      >
        {place.branches.length > 1 && <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />}
      </PageHeader>
      <Notice message={notice} />

      {current === undefined ? (
        <Loading shape="list" />
      ) : current === null ? (
        <Start businessId={businessId} branchId={branchId} manager={manager} onStarted={(value) => setCount({ branchId: value.branchId, value })} />
      ) : (
        <OpenCount
          businessId={businessId}
          count={current}
          onChange={(value) => setCount({ branchId: value.branchId, value })}
          onClosed={(message) => {
            setCount({ branchId: current.branchId, value: null });
            setNotice(message);
          }}
          onNotice={setNotice}
        />
      )}
    </Page>
  );
}

function Start({ businessId, branchId, manager, onStarted }: { businessId: string; branchId: string | null; manager: boolean; onStarted: (count: StockCount) => void }) {
  const [name, setName] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  if (!manager) {
    return <Empty title="No hay una toma abierta" detail="Cuando quien maneja el stock la empiece, aquí podrás contar." />;
  }

  async function start(event: FormEvent) {
    event.preventDefault();
    if (!branchId) return;
    setBusy(true);
    setProblem(null);
    try {
      onStarted(await api.startStockCount(businessId, branchId, name.trim() || undefined));
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={start} className="mt-6 space-y-4 rounded-xl border border-rule bg-shelf-raised p-5">
      <TextField label="Qué vas a contar" hint="Por ejemplo: toda la tienda, o el estante de abarrotes." placeholder="Toda la tienda" value={name} onChange={(event) => setName(event.target.value)} maxLength={80} />
      <ul className="space-y-1.5 text-sm text-ink-soft">
        <li>Tu equipo cuenta sin ver cuánto dice el sistema: así cuenta lo que de verdad hay.</li>
        <li>Tú revisas lo que falta y lo que sobra, en soles, y confirmas todo junto.</li>
        <li>Lo que no se cuente no cambia.</li>
      </ul>
      <FormProblem message={problem} />
      <button type="submit" disabled={busy} className="h-11 rounded-xl bg-ink px-5 font-semibold text-counter transition-opacity hover:opacity-90 disabled:opacity-60">
        {busy ? "Empezando" : "Empezar a contar"}
      </button>
    </form>
  );
}

function OpenCount({
  businessId,
  count,
  onChange,
  onClosed,
  onNotice,
}: {
  businessId: string;
  count: StockCount;
  onChange: (count: StockCount) => void;
  onClosed: (message: string) => void;
  onNotice: (message: string) => void;
}) {
  const [query, setQuery] = useState("");
  const [editing, setEditing] = useState<string | null>(null);
  const [searched, setSearched] = useState<{ query: string; items: CountItem[] } | null>(null);
  const typed = query.trim();
  useEffect(() => {
    if (!typed || count.pendingTotal <= count.pending.length) return;
    let active = true;
    const timer = window.setTimeout(() => {
      api.stockCountPending(businessId, count.id, typed).then(
        (items) => active && setSearched({ query: typed, items }),
        () => active && setSearched({ query: typed, items: [] }),
      );
    }, 250);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [businessId, count.id, count.pending.length, count.pendingTotal, typed]);
  const everythingHere = count.pendingTotal <= count.pending.length;
  const found = !typed || everythingHere ? itemsToCount(count.pending, query) : searched?.query === typed ? searched.items : [];
  const reviewed = forReview(count.lines);

  return (
    <div className="mt-6 space-y-10">
      <Section title="Por contar" note={count.pendingTotal > count.pending.length ? `Se muestran ${count.pending.length} de ${count.pendingTotal}. Busca por nombre para encontrar el resto.` : undefined}>
        <label className="relative block">
          <span className="sr-only">Buscar producto</span>
          <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-faint" aria-hidden />
          <input type="search" value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Busca por nombre" className={`${controlClass} pl-9`} />
        </label>
        {found.length === 0 ? (
          <p className="py-4 text-ink-soft">{count.pendingTotal === 0 ? "Ya contaste todo." : "Nada por contar con ese nombre."}</p>
        ) : (
          <ul className="mt-2 divide-y divide-rule-soft">
            {found.map((item) => (
              <li key={item.variantId}>
                {editing === item.variantId ? (
                  <CountForm
                    businessId={businessId}
                    countId={count.id}
                    item={item}
                    onSaved={(value, text) => {
                      setEditing(null);
                      setQuery("");
                      onChange(value);
                      onNotice(text);
                    }}
                    onCancel={() => setEditing(null)}
                  />
                ) : (
                  <button type="button" onClick={() => setEditing(item.variantId)} className="flex min-h-12 w-full items-center justify-between gap-3 py-2 text-left hover:bg-well/60">
                    <span className="min-w-0 truncate font-medium">{item.name}</span>
                    <span className="shrink-0 text-sm text-ink-soft">Contar</span>
                  </button>
                )}
              </li>
            ))}
          </ul>
        )}
      </Section>

      {count.lines.length > 0 && (
        <Section title="Contado" note={count.mayConfirm ? "Lo que falta y lo que sobra se compara con lo que el sistema tenía al momento de contar." : undefined}>
          <ul className="divide-y divide-rule-soft">
            {reviewed.map((line) => (
              <li key={line.variantId}>
                {editing === line.variantId ? (
                  <CountForm
                    businessId={businessId}
                    countId={count.id}
                    item={line}
                    initial={line.counted}
                    onSaved={(value, text) => {
                      setEditing(null);
                      onChange(value);
                      onNotice(text);
                    }}
                    onCancel={() => setEditing(null)}
                  />
                ) : (
                  <button type="button" onClick={() => setEditing(line.variantId)} className="flex min-h-12 w-full items-center justify-between gap-3 py-2 text-left hover:bg-well/60">
                    <span className="min-w-0">
                      <span className="block truncate font-medium">{line.name}</span>
                      <span className="block text-[13px] text-ink-soft">
                        {formatStock(line.counted, line.unit as StockUnit)}
                        {line.countedBy ? ` · ${line.countedBy}` : ""}
                      </span>
                    </span>
                    {line.difference != null && <Difference difference={line.difference} unit={line.unit as StockUnit} valueCents={line.differenceValueCents} />}
                  </button>
                )}
              </li>
            ))}
          </ul>
        </Section>
      )}

      {count.mayConfirm && <Review businessId={businessId} count={count} onClosed={onClosed} onChange={onChange} />}
    </div>
  );
}

function Difference({ difference, unit, valueCents }: { difference: number; unit: StockUnit; valueCents?: number | null }) {
  if (difference === 0) {
    return (
      <span className="inline-flex shrink-0 items-center gap-1 text-sm font-medium text-stamp">
        <Check className="size-4" aria-hidden />
        Cuadra
      </span>
    );
  }
  const missing = difference < 0;
  return (
    <span className={`shrink-0 text-right text-sm font-semibold ${missing ? "text-danger" : "text-warn"}`}>
      {missing ? "Falta" : "Sobra"} {formatStock(Math.abs(difference), unit)}
      {valueCents != null && valueCents !== 0 && <span className="block font-mono text-[13px] font-medium tabular">{formatMoney(Math.abs(valueCents))}</span>}
    </span>
  );
}

function CountForm({
  businessId,
  countId,
  item,
  initial,
  onSaved,
  onCancel,
}: {
  businessId: string;
  countId: string;
  item: CountItem;
  initial?: number;
  onSaved: (count: StockCount, notice: string) => void;
  onCancel: () => void;
}) {
  const [text, setText] = useState(initial != null ? thousandthsToText(initial) : "");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const unit = item.unit as StockUnit;

  async function save(event: FormEvent) {
    event.preventDefault();
    const quantity = toThousandths(text);
    if (quantity == null || quantity < 0) {
      setProblem("Escribe cuánto hay. Si no hay nada, escribe 0.");
      return;
    }
    setBusy(true);
    setProblem(null);
    try {
      const value = await api.countStockLine(businessId, countId, item.productId, item.variantId, quantity);
      onSaved(value, `${item.name}: ${formatStock(quantity, unit)}`);
    } catch (reason) {
      setProblem(errorMessage(reason));
      setBusy(false);
    }
  }

  return (
    <form onSubmit={save} className="space-y-2 py-3">
      <p className="font-medium">{item.name}</p>
      <div className="flex items-center gap-2">
        <label className="sr-only" htmlFor={`count-${item.variantId}`}>
          Cuánto hay de {item.name}
        </label>
        <input
          id={`count-${item.variantId}`}
          autoFocus
          inputMode="decimal"
          value={text}
          onChange={(event) => setText(event.target.value)}
          placeholder="Cuánto hay"
          className={`${controlClass} max-w-40 font-mono tabular`}
        />
        <span className="text-sm text-ink-soft">{unitLabels[unit].short}</span>
        <button type="submit" disabled={busy} className="ml-auto h-12 rounded-lg bg-ink px-4 font-semibold text-counter disabled:opacity-60">
          {busy ? "Guardando" : "Guardar"}
        </button>
        <button type="button" onClick={onCancel} className="h-12 px-2 text-sm font-medium text-ink-soft hover:text-ink">
          Volver
        </button>
      </div>
      <FormProblem message={problem} />
    </form>
  );
}

function Review({ businessId, count, onClosed, onChange }: { businessId: string; count: StockCount; onClosed: (message: string) => void; onChange: (count: StockCount) => void }) {
  const [step, setStep] = useState<"idle" | "confirm" | "cancel">("idle");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(() => crypto.randomUUID());
  const changes = count.lines.filter((line) => (line.difference ?? 0) !== 0).length;

  async function confirm() {
    setBusy(true);
    setProblem(null);
    try {
      const reviewedUntil = count.lines.map((line) => line.countedAt).sort().at(-1);
      const done = await api.confirmStockCount(businessId, count.id, { reviewedLines: count.lines.length, reviewedUntil }, key);
      const adjusted = done.adjusted === 0 ? "Listo: todo cuadró, no hubo que ajustar nada." : `Listo: se ajustaron ${done.adjusted} ${done.adjusted === 1 ? "producto" : "productos"}.`;
      onClosed(done.skipped > 0 ? `${adjusted} ${done.skipped === 1 ? "1 producto se cuenta" : `${done.skipped} productos se cuentan`} desde su ficha.` : adjusted);
    } catch (reason) {
      setProblem(errorMessage(reason));
      setBusy(false);
      setStep("idle");
      if (reason instanceof ApiError && reason.code === "COUNT_CHANGED") onChange(await api.stockCount(businessId, count.id));
    }
  }

  async function cancel() {
    setBusy(true);
    setProblem(null);
    try {
      await api.cancelStockCount(businessId, count.id);
      onClosed("La toma se canceló. El stock no cambió.");
    } catch (reason) {
      setProblem(errorMessage(reason));
      setBusy(false);
    }
  }

  return (
    <section aria-label="Confirmar la toma" className="sticky bottom-0 -mx-4 border-t border-rule bg-counter/95 px-4 py-4 backdrop-blur sm:mx-0 sm:rounded-xl sm:border">
      {count.missingValueCents != null && (
        <dl className="mb-3 flex flex-wrap gap-x-6 gap-y-1 text-sm">
          <div className="flex gap-1.5">
            <dt className="text-ink-soft">Falta</dt>
            <dd className="font-mono font-semibold text-danger tabular">{formatMoney(count.missingValueCents)}</dd>
          </div>
          <div className="flex gap-1.5">
            <dt className="text-ink-soft">Sobra</dt>
            <dd className="font-mono font-semibold tabular">{formatMoney(count.foundValueCents ?? 0)}</dd>
          </div>
          <dd className="text-ink-soft">a lo que costó</dd>
        </dl>
      )}
      <FormProblem message={problem} />
      {step === "idle" && (
        <div className="flex flex-wrap items-center gap-3">
          <button type="button" disabled={count.lines.length === 0} onClick={() => setStep("confirm")} className="h-11 rounded-xl bg-sign px-5 font-semibold text-on-sign disabled:opacity-50">
            Confirmar la toma
          </button>
          <button type="button" onClick={() => setStep("cancel")} className="h-11 px-2 text-sm font-medium text-ink-soft underline-offset-4 hover:text-ink hover:underline">
            Cancelar la toma
          </button>
        </div>
      )}
      {step === "confirm" && (
        <div className="space-y-3">
          <p className="text-sm">
            {changes === 0 ? "Todo lo contado cuadra; no se ajustará nada." : `Se ajustará el stock de ${changes} ${changes === 1 ? "producto" : "productos"}. Lo que no contaste no cambia.`}
          </p>
          <div className="flex flex-wrap gap-3">
            <button type="button" disabled={busy} onClick={() => void confirm()} className="h-11 rounded-xl bg-sign px-5 font-semibold text-on-sign disabled:opacity-60">
              {busy ? "Aplicando" : "Sí, aplicar"}
            </button>
            <button type="button" disabled={busy} onClick={() => setStep("idle")} className="h-11 px-2 text-sm font-medium text-ink-soft hover:text-ink">
              Seguir contando
            </button>
          </div>
        </div>
      )}
      {step === "cancel" && (
        <div className="space-y-3">
          <p className="text-sm">Se descarta lo contado y el stock queda como está.</p>
          <div className="flex flex-wrap gap-3">
            <button type="button" disabled={busy} onClick={() => void cancel()} className="h-11 rounded-xl border border-rule-strong px-5 font-semibold disabled:opacity-60">
              {busy ? "Cancelando" : "Sí, cancelar"}
            </button>
            <button type="button" disabled={busy} onClick={() => setStep("idle")} className="h-11 px-2 text-sm font-medium text-ink-soft hover:text-ink">
              Seguir contando
            </button>
          </div>
        </div>
      )}
    </section>
  );
}
