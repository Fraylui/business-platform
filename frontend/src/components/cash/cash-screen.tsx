"use client";

import { Banknote, LoaderCircle, Lock, LockOpen, Minus, Plus, Receipt, Settings2, ShoppingBasket, Smartphone } from "lucide-react";
import { useCallback, useEffect, useMemo, useState, type ReactNode } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { BranchPicker, MoneyMix, PageHeader } from "@/components/ui/page";
import { Chips, FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { Sheet } from "@/components/sheet";
import { CASH_MODES, differenceText, modeLabel, salesRows, type CashMode } from "@/domain/cash";
import { methodLabel, PAYMENT_METHODS } from "@/domain/counter";
import { formatMoney, parseMoney } from "@/domain/money";
import {
  api,
  ApiError,
  errorMessage,
  newIdempotencyKey,
  type Branch,
  type CashCount,
  type CashDay,
  type CashSession,
  type CashStatus,
  type MyAccess,
  type Permission,
  type SaleSettings,
  type CreditWalletPending,
  type WalletPending,
} from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";

const timeOf = new Intl.DateTimeFormat("es-PE", { timeStyle: "short", timeZone: "America/Lima" });
const dayAndTime = new Intl.DateTimeFormat("es-PE", { dateStyle: "medium", timeStyle: "short", timeZone: "America/Lima" });

type Action = "FLOAT" | "EXPENSE" | "COUNT" | "OPEN" | "CASH_IN" | "CASH_OUT" | "CLOSE";

const ACTIONS: Record<Action, { title: string; amount: string; note: string; noteRequired: boolean; submit: string }> = {
  FLOAT: { title: "Sencillo inicial", amount: "¿Con cuánto sencillo empiezas?", note: "Nota (opcional)", noteRequired: false, submit: "Guardar" },
  EXPENSE: { title: "Anotar gasto", amount: "¿Cuánto se gastó?", note: "¿En qué se gastó?", noteRequired: true, submit: "Anotar gasto" },
  COUNT: { title: "Contar efectivo", amount: "¿Cuánto efectivo hay?", note: "Nota (opcional)", noteRequired: false, submit: "Guardar conteo" },
  OPEN: { title: "Abrir caja", amount: "¿Con cuánto sencillo empiezas?", note: "", noteRequired: false, submit: "Abrir caja" },
  CASH_IN: { title: "Ingreso de efectivo", amount: "¿Cuánto entra?", note: "¿Por qué entra?", noteRequired: true, submit: "Registrar ingreso" },
  CASH_OUT: { title: "Retiro de efectivo", amount: "¿Cuánto sale?", note: "¿Por qué sale?", noteRequired: true, submit: "Registrar retiro" },
  CLOSE: { title: "Cerrar caja", amount: "Cuenta el efectivo. ¿Cuánto hay?", note: "Nota (si no cuadra, explica por qué)", noteRequired: false, submit: "Cerrar caja" },
};

export function CashScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <CashWorkspace key={business.id} businessId={business.id} />}
    </div>
  );
}

interface Place {
  access: MyAccess;
  branches: Branch[];
}

function CashWorkspace({ businessId }: { businessId: string }) {
  const [place, setPlace] = useState<Place | null>(null);
  const [branchId, setBranchId] = useState<string | null>(null);
  const [failure, setFailure] = useState<string | null>(null);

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

  if (failure) return <Centered title="No se pudo abrir la caja" detail={failure} />;
  if (!place) return <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;
  const can = (permission: Permission) => place.access.owner || permission in place.access.permissions;
  if (!branchId || !(can("CASH_OPERATE") || can("CASH_VIEW") || can("SALES_SELL"))) {
    return <Centered title="Sin acceso a la caja" detail="Tu rol no puede ver ni manejar el dinero de este negocio." />;
  }
  return (
    <main className="mx-auto w-full max-w-5xl px-4 py-6 sm:px-10 sm:py-10">
      <PageHeader area="Operación" title="Caja" lead="El dinero del cajón: lo que debe haber, de dónde vino y a dónde fue.">
        <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />
      </PageHeader>
      <BranchCash
        key={branchId}
        businessId={businessId}
        branchId={branchId}
        canOperate={can("CASH_OPERATE")}
        canView={can("CASH_VIEW")}
        canConfigure={can("BUSINESS_CONFIGURE")}
      />
    </main>
  );
}

interface BranchCashProps {
  businessId: string;
  branchId: string;
  canOperate: boolean;
  canView: boolean;
  canConfigure: boolean;
}

function BranchCash({ businessId, branchId, canOperate, canView, canConfigure }: BranchCashProps) {
  const [status, setStatus] = useState<CashStatus | null>(null);
  const [day, setDay] = useState<CashDay | null>(null);
  const [wallets, setWallets] = useState<PendingWallet[]>([]);
  const [failure, setFailure] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  const [action, setAction] = useState<Action | null>(null);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [saleSettingsOpen, setSaleSettingsOpen] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [closed, setClosed] = useState<CashSession | null>(null);

  const reload = useCallback((message?: string) => {
    setRevision((value) => value + 1);
    if (message) setNotice(message);
  }, []);

  useEffect(() => {
    let active = true;
    api.cashStatus(businessId, branchId).then(
      async (current) => {
        const [today, pending, credits] = await Promise.all([
          current.mode === "INCOME_ONLY" ? api.cashDay(businessId, branchId) : Promise.resolve(null),
          canView ? api.walletsPending(businessId, branchId).catch(() => [] as WalletPending[]) : Promise.resolve([] as WalletPending[]),
          canView ? api.creditWalletsPending(businessId, branchId).catch(() => [] as CreditWalletPending[]) : Promise.resolve([] as CreditWalletPending[]),
        ]);
        if (!active) return;
        setStatus(current);
        setDay(today);
        setWallets(pendingWallets(businessId, pending, credits));
        setFailure(null);
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, canView, revision]);

  useEffect(() => {
    if (!notice) return;
    const timer = window.setTimeout(() => setNotice(null), 2800);
    return () => window.clearTimeout(timer);
  }, [notice]);

  if (failure) return <div className="mt-6"><FormProblem message={failure} /></div>;
  if (!status) return <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;

  const session = status.currentSession;

  return (
    <>
      <div className="mt-6 flex flex-wrap items-center justify-between gap-2 border-y border-rule py-2.5">
        <p className="text-sm text-ink-soft">
          Modo <span className="ml-1 inline-flex h-6 items-center rounded-full bg-well px-2.5 text-xs font-semibold text-ink">{modeLabel(status.mode)}</span>
        </p>
        {canConfigure && (
          <span className="flex flex-wrap gap-1">
            <button type="button" onClick={() => setSettingsOpen(true)} className="inline-flex h-9 items-center gap-2 rounded-lg px-3 text-sm font-medium text-ink-mid hover:bg-well hover:text-ink">
              <Settings2 className="size-4" aria-hidden />
              Cambiar modo
            </button>
            <button type="button" onClick={() => setSaleSettingsOpen(true)} className="inline-flex h-9 items-center gap-2 rounded-lg px-3 text-sm font-medium text-ink-mid hover:bg-well hover:text-ink">
              <ShoppingBasket className="size-4" aria-hidden />
              Ajustes de venta
            </button>
          </span>
        )}
      </div>

      {status.mode === "INCOME_ONLY" && day && <TodayCash day={day} canOperate={canOperate} onAction={setAction} />}

      {status.mode !== "INCOME_ONLY" &&
        (session ? (
          <OpenSession session={session} canOperate={canOperate} onAction={setAction} />
        ) : (
          <ClosedRegister status={status} canOperate={canOperate} last={closed} onOpen={() => setAction("OPEN")} />
        ))}

      {canView && <WalletReviews wallets={wallets} onReviewed={() => reload("Pago revisado")} />}

      {notice && (
        <p role="status" className="fixed inset-x-4 bottom-5 z-50 mx-auto max-w-sm rounded-xl bg-ink px-4 py-3 text-center font-semibold text-counter shadow-float">
          {notice}
        </p>
      )}

      <Sheet open={action !== null} title={action ? ACTIONS[action].title : ""} onClose={() => setAction(null)}>
        {action && (
          <MoneyForm
            key={action}
            action={action}
            registers={status.mode === "MULTIPLE" ? status.registers.filter((register) => !register.openSessionId) : []}
            onSubmit={async ({ cents, note, registerId }, key) => {
              switch (action) {
                case "FLOAT":
                case "EXPENSE":
                  await api.recordDayMovement(businessId, branchId, { type: action, amountCents: cents, note: note || undefined }, key);
                  return "Guardado";
                case "COUNT": {
                  const count: CashCount = await api.countCash(businessId, branchId, { countedCents: cents, note: note || undefined }, key);
                  return differenceText(count.differenceCents).text;
                }
                case "OPEN":
                  await api.openCashSession(businessId, branchId, { openingCents: cents, registerId: registerId ?? undefined }, key);
                  setClosed(null);
                  return "Caja abierta";
                case "CASH_IN":
                case "CASH_OUT":
                  await api.recordCashMovement(businessId, session!.id, { type: action, amountCents: cents, note }, key);
                  return action === "CASH_IN" ? "Ingreso registrado" : "Retiro registrado";
                case "CLOSE": {
                  const result = await api.closeCashSession(businessId, session!.id, { countedCents: cents, note: note || undefined }, key);
                  setClosed(result);
                  return "Caja cerrada";
                }
              }
            }}
            onDone={(message) => {
              setAction(null);
              reload(message);
            }}
          />
        )}
      </Sheet>

      <Sheet open={saleSettingsOpen} title="Ajustes de venta" onClose={() => setSaleSettingsOpen(false)}>
        {saleSettingsOpen && (
          <SaleSettingsForm
            businessId={businessId}
            onSaved={() => {
              setSaleSettingsOpen(false);
              reload("Ajustes de venta guardados");
            }}
          />
        )}
      </Sheet>

      <Sheet open={settingsOpen} title="Modo de caja" onClose={() => setSettingsOpen(false)}>
        {settingsOpen && (
          <CashSettings
            businessId={businessId}
            branchId={branchId}
            status={status}
            onSaved={(message) => {
              setSettingsOpen(false);
              reload(message);
            }}
          />
        )}
      </Sheet>
    </>
  );
}

function Centered({ title, detail }: { title: string; detail: string }) {
  return (
    <main className="grid min-h-[60dvh] place-items-center px-4 text-center">
      <div>
        <p className="font-display text-2xl font-semibold tracking-tight">{title}</p>
        <p className="mx-auto mt-2 max-w-sm text-ink-mid">{detail}</p>
      </div>
    </main>
  );
}

function ActionButton({ icon, label, onClick, strong = false }: { icon: ReactNode; label: string; onClick: () => void; strong?: boolean }) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={`inline-flex h-11 items-center justify-center gap-2 rounded-lg px-4 text-sm font-semibold transition-colors ${
        strong ? "bg-sign text-on-sign hover:bg-sign-pressed" : "border border-rule bg-shelf-raised hover:border-rule-strong"
      }`}
    >
      {icon}
      {label}
    </button>
  );
}

interface TapeLine {
  label: string;
  cents: number;
  sign?: "+" | "−";
  /** Printed even when it is zero, because the zero is the news (nothing counted). */
  always?: boolean;
}

/**
 * The drawer's reckoning printed like the closing ticket of a register: where the cash came from and where it went,
 * down to what should be there. Lines with nothing are left out so the ticket stays short.
 */
function CashTape({ title, at, lines, totalLabel, totalCents, children }: { title: string; at?: string; lines: TapeLine[]; totalLabel: string; totalCents: number; children?: ReactNode }) {
  const shown = lines.filter((line, index) => index === 0 || line.always || line.cents !== 0);
  return (
    <div className="torn-paper paper-shadow w-full px-5 pt-5 pb-6 font-mono text-[13px]">
      <p className="flex justify-between text-[10.5px] tracking-[0.1em] text-paper-ink-soft uppercase">
        <span>{title}</span>
        <span>{at ? dayAndTime.format(new Date(at)) : timeOf.format(new Date())}</span>
      </p>
      <dl className="mt-3 space-y-1.5">
        {shown.map((line) => (
          <div key={line.label} className="flex items-baseline justify-between gap-3">
            <dt className="text-paper-ink-soft">{line.label}</dt>
            <dd className="tabular">
              {line.sign ? `${line.sign} ` : ""}
              {formatMoney(line.cents)}
            </dd>
          </div>
        ))}
      </dl>
      <span className="dashed-rule mt-3 block" aria-hidden />
      <p className="mt-2.5 flex items-baseline justify-between gap-3 text-[15px] font-semibold">
        <span>{totalLabel}</span>
        <span className="tabular">{formatMoney(totalCents)}</span>
      </p>
      {children}
    </div>
  );
}

/** The drawer at a glance: the figure that matters, what to do next, and the reckoning beside it. */
function DrawerLayout({ label, figure, lead, actions, tape, after }: { label: string; figure: ReactNode; lead?: ReactNode; actions?: ReactNode; tape?: ReactNode; after?: ReactNode }) {
  return (
    <>
      <div className="mt-8 grid items-start gap-8 lg:grid-cols-[minmax(0,1fr)_22rem] lg:gap-12">
        <div className="min-w-0">
          {lead}
          <p className="mt-4 text-sm text-ink-soft">{label}</p>
          <div className="mt-1">{figure}</div>
          {actions && <div className="mt-6 flex flex-wrap gap-2">{actions}</div>}
        </div>
        {tape}
      </div>
      {after}
    </>
  );
}

function BigMoney({ cents }: { cents: number }) {
  return <p className="font-display text-[3rem] leading-none font-semibold sm:text-[3.75rem]">{formatMoney(cents)}</p>;
}

function SalesByMethod({ totals }: { totals: { method: CashDay["salesByMethod"][number]["method"]; amountCents: number }[] }) {
  const rows = salesRows(totals).filter((row) => row.amountCents > 0);
  const total = rows.reduce((sum, row) => sum + row.amountCents, 0);
  return (
    <section aria-label="Ventas por medio de pago" className="mt-12 border-t border-rule pt-6">
      <div className="mb-4 flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="font-display text-[15px] font-semibold">Ventas por medio de pago</h2>
        <p className="text-sm text-ink-soft">
          Vendido <span className="font-mono font-semibold text-ink tabular">{formatMoney(total)}</span>
        </p>
      </div>
      {rows.length === 0 ? <p className="text-sm text-ink-soft">Todavía no hay ventas.</p> : <MoneyMix totals={rows} />}
    </section>
  );
}

function TodayCash({ day, canOperate, onAction }: { day: CashDay; canOperate: boolean; onAction: (action: Action) => void }) {
  const visible = day.expectedCashCents != null;
  const cashSales = day.salesByMethod.filter((total) => total.method === "CASH").reduce((sum, total) => sum + total.amountCents, 0);
  const cashCollected = (day.collectionsByMethod ?? []).filter((total) => total.method === "CASH").reduce((sum, total) => sum + total.amountCents, 0);
  return (
    <section aria-label="Efectivo de hoy">
      <DrawerLayout
        label={visible ? "Efectivo que debe haber hoy" : "Efectivo de hoy"}
        figure={visible ? <BigMoney cents={day.expectedCashCents ?? 0} /> : <p className="text-ink-mid">Tu rol puede anotar movimientos, pero no ver cuánto efectivo hay.</p>}
        lead={day.lastCount ? <LastCount count={day.lastCount} /> : undefined}
        actions={
          canOperate ? (
            <>
              <ActionButton icon={<Banknote className="size-4" aria-hidden />} label="Contar efectivo" onClick={() => onAction("COUNT")} strong />
              <ActionButton icon={<Receipt className="size-4" aria-hidden />} label="Anotar gasto" onClick={() => onAction("EXPENSE")} />
              <ActionButton icon={<Plus className="size-4" aria-hidden />} label="Sencillo inicial" onClick={() => onAction("FLOAT")} />
            </>
          ) : undefined
        }
        tape={
          visible ? (
            <CashTape
              title="Cuadre de hoy"
              totalLabel="Debe haber"
              totalCents={day.expectedCashCents ?? 0}
              lines={[
                { label: "Sencillo inicial", cents: day.floatCents ?? 0 },
                { label: "Ventas en efectivo", cents: cashSales, sign: "+" },
                { label: "Cobros de fiado y separados", cents: cashCollected, sign: "+" },
                { label: "Devoluciones en efectivo", cents: day.refundsCents ?? 0, sign: "−" },
                { label: "Pagos a proveedores", cents: day.supplierPaymentsCents ?? 0, sign: "−" },
                { label: "Pago de comisiones", cents: day.commissionPaymentsCents ?? 0, sign: "−" },
                { label: "Gastos en efectivo", cents: day.expensesCents ?? 0, sign: "−" },
              ]}
            />
          ) : undefined
        }
        after={visible ? <SalesByMethod totals={day.salesByMethod} /> : undefined}
      />
    </section>
  );
}

function LastCount({ count }: { count: CashCount }) {
  const difference = differenceText(count.differenceCents);
  const tone = difference.tone === "ok" ? "bg-stamp-wash text-stamp" : difference.tone === "short" ? "bg-danger/10 text-danger" : "bg-warn-wash text-warn";
  return (
    <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-ink-soft">
      <span className={`inline-flex h-6 items-center rounded-full px-2.5 text-xs font-semibold ${tone}`}>{difference.text}</span>
      <span>
        Último conteo a las {timeOf.format(new Date(count.countedAt))}
        {count.countedByName ? ` por ${count.countedByName}` : ""}: <span className="font-mono text-ink tabular">{formatMoney(count.countedCents)}</span>
        {count.note ? ` · ${count.note}` : ""}
      </span>
    </p>
  );
}

const cashOf = (totals: { method: string; amountCents: number }[]) =>
  totals.filter((total) => total.method === "CASH").reduce((sum, total) => sum + total.amountCents, 0);

function OpenSession({ session, canOperate, onAction }: { session: CashSession; canOperate: boolean; onAction: (action: Action) => void }) {
  const visible = session.expectedCents != null;
  return (
    <section aria-label="Caja abierta">
      <DrawerLayout
        lead={
          <div>
            <p className="inline-flex items-center gap-2 rounded-full bg-stamp-wash px-3 py-1 text-sm font-semibold text-stamp">
              <span className="size-2 rounded-full bg-stamp" aria-hidden />
              {session.registerName} abierta
            </p>
            <p className="mt-2 text-sm text-ink-soft">
              La abrió {session.openedByName ?? "alguien del equipo"} el {dayAndTime.format(new Date(session.openedAt))} con {formatMoney(session.openingCents)}.
            </p>
          </div>
        }
        label="Efectivo que debe haber"
        figure={visible ? <BigMoney cents={session.expectedCents ?? 0} /> : <p className="max-w-md text-ink-mid">Al cerrar contarás el efectivo sin ver el monto esperado, para que el conteo sea honesto.</p>}
        actions={
          canOperate ? (
            <>
              <ActionButton icon={<Lock className="size-4" aria-hidden />} label="Cerrar caja" onClick={() => onAction("CLOSE")} strong />
              <ActionButton icon={<Plus className="size-4" aria-hidden />} label="Ingreso" onClick={() => onAction("CASH_IN")} />
              <ActionButton icon={<Minus className="size-4" aria-hidden />} label="Retiro" onClick={() => onAction("CASH_OUT")} />
            </>
          ) : undefined
        }
        tape={
          visible ? (
            <CashTape
              title={session.registerName}
              totalLabel="Debe haber"
              totalCents={session.expectedCents ?? 0}
              lines={[
                { label: "Sencillo inicial", cents: session.openingCents },
                { label: "Ventas en efectivo", cents: cashOf(session.salesByMethod), sign: "+" },
                { label: "Cobros de fiado y separados", cents: cashOf(session.collectionsByMethod ?? []), sign: "+" },
                { label: "Ingresos", cents: session.cashInCents ?? 0, sign: "+" },
                { label: "Devoluciones en efectivo", cents: session.refundsCents ?? 0, sign: "−" },
                { label: "Pagos a proveedores", cents: session.supplierPaymentsCents ?? 0, sign: "−" },
                { label: "Pago de comisiones", cents: session.commissionPaymentsCents ?? 0, sign: "−" },
                { label: "Retiros", cents: session.cashOutCents ?? 0, sign: "−" },
              ]}
            />
          ) : undefined
        }
        after={visible ? <SalesByMethod totals={session.salesByMethod} /> : undefined}
      />
    </section>
  );
}

function ClosedRegister({ status, canOperate, last, onOpen }: { status: CashStatus; canOperate: boolean; last: CashSession | null; onOpen: () => void }) {
  const othersOpen = status.registers.filter((register) => register.openSessionId);
  const closedTape =
    last && last.differenceCents != null ? (
      <CashTape
        title="Cierre de caja"
        at={last.closedAt}
        totalLabel={differenceText(last.differenceCents).text}
        totalCents={Math.abs(last.differenceCents)}
        lines={[
          { label: "Debía haber", cents: last.expectedCents ?? 0 },
          { label: "Contaste", cents: last.countedCents ?? 0, always: true },
        ]}
      >
        <p className={`mt-3 text-center font-sans text-sm font-semibold ${last.differenceCents === 0 ? "text-paper-stamp" : "text-danger"}`}>
          {last.differenceCents === 0 ? "Todo en orden" : "Quedó anotado con su explicación"}
        </p>
      </CashTape>
    ) : undefined;
  return (
    <section aria-label="Caja cerrada">
      <DrawerLayout
        lead={
          <p className="inline-flex items-center gap-2 rounded-full bg-well px-3 py-1 text-sm font-semibold text-ink-mid">
            <span className="size-2 rounded-full bg-ink-faint" aria-hidden />
            Cerrada
          </p>
        }
        label="No tienes una caja abierta."
        figure={<p className="max-w-md text-ink-mid">Ábrela para poder cobrar en el mostrador.</p>}
        actions={
          canOperate ? (
            <ActionButton icon={<LockOpen className="size-4" aria-hidden />} label="Abrir caja" onClick={onOpen} strong />
          ) : (
            <p className="text-sm text-ink-soft">Tu rol no puede abrir caja.</p>
          )
        }
        tape={closedTape}
        after={
          othersOpen.length > 0 ? (
            <ul className="mt-8 space-y-1 text-sm text-ink-soft">
              {othersOpen.map((register) => (
                <li key={register.id}>
                  {register.name}: abierta por {register.openedByName ?? "otra persona"}
                </li>
              ))}
            </ul>
          ) : undefined
        }
      />
    </section>
  );
}

interface MoneyFormProps {
  action: Action;
  registers: CashStatus["registers"];
  onSubmit: (values: { cents: number; note: string; registerId: string | null }, idempotencyKey: string) => Promise<string>;
  onDone: (message: string) => void;
}

function MoneyForm({ action, registers, onSubmit, onDone }: MoneyFormProps) {
  const config = ACTIONS[action];
  const [amount, setAmount] = useState("");
  const [note, setNote] = useState("");
  const [registerId, setRegisterId] = useState<string | null>(registers[0]?.id ?? null);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [needsNote, setNeedsNote] = useState(config.noteRequired);
  const [key] = useState(newIdempotencyKey);
  const allowsZero = action === "OPEN" || action === "COUNT" || action === "CLOSE";
  const cents = amount ? parseMoney(amount) : allowsZero ? 0 : null;

  return (
    <form
      className="space-y-4 px-5 py-4"
      onSubmit={async (event) => {
        event.preventDefault();
        if (cents === null || (!allowsZero && cents <= 0)) {
          setProblem("Escribe un monto válido.");
          return;
        }
        if (needsNote && !note.trim()) {
          setProblem("Escribe el motivo.");
          return;
        }
        setBusy(true);
        setProblem(null);
        try {
          onDone(await onSubmit({ cents, note: note.trim(), registerId }, key));
        } catch (reason) {
          if (reason instanceof ApiError && reason.code === "CLOSING_NOTE_REQUIRED") setNeedsNote(true);
          setProblem(errorMessage(reason));
        } finally {
          setBusy(false);
        }
      }}
    >
      {action === "OPEN" && registers.length > 1 && (
        <Chips legend="¿Qué caja abres?" options={registers.map((register) => ({ value: register.id, label: register.name }))} value={registerId ?? ""} onChange={setRegisterId} />
      )}
      <TextField
        label={config.amount}
        value={amount}
        onChange={(event) => setAmount(event.target.value.replace(/[^\d.,]/g, ""))}
        inputMode="decimal"
        autoComplete="off"
        placeholder="0.00"
        autoFocus
      />
      {action !== "OPEN" && (
        <TextField
          label={needsNote && !config.noteRequired ? "Explica por qué no cuadra" : config.note}
          value={note}
          onChange={(event) => setNote(event.target.value)}
          maxLength={200}
          autoComplete="off"
        />
      )}
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        {config.submit}
      </PrimaryButton>
    </form>
  );
}

function CashSettings({ businessId, branchId, status, onSaved }: { businessId: string; branchId: string; status: CashStatus; onSaved: (message: string) => void }) {
  const [mode, setMode] = useState<CashMode>(status.mode);
  const [registerName, setRegisterName] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key, setKey] = useState(newIdempotencyKey);
  const chosen = useMemo(() => CASH_MODES.find((option) => option.id === mode), [mode]);

  const save = async () => {
    setBusy(true);
    setProblem(null);
    try {
      await api.changeCashMode(businessId, branchId, mode);
      onSaved("Modo de caja guardado");
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  const addRegister = async () => {
    if (!registerName.trim()) return;
    setBusy(true);
    setProblem(null);
    try {
      await api.createCashRegister(businessId, branchId, registerName.trim(), key);
      setKey(newIdempotencyKey());
      setRegisterName("");
      onSaved("Caja creada");
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-5 px-5 py-4">
      <fieldset>
        <legend className="text-sm font-semibold">¿Cómo controla su dinero esta sucursal?</legend>
        <div className="mt-2 space-y-2">
          {CASH_MODES.map((option) => (
            <label key={option.id} className={`flex cursor-pointer gap-3 rounded-xl border p-3 ${mode === option.id ? "border-ink bg-shelf-raised" : "border-rule"}`}>
              <input type="radio" name="cash-mode" checked={mode === option.id} onChange={() => setMode(option.id)} className="mt-1 size-5 accent-[var(--sign)]" />
              <span>
                <span className="block font-semibold">{option.label}</span>
                <span className="block text-sm text-ink-soft">{option.detail}</span>
              </span>
            </label>
          ))}
        </div>
      </fieldset>
      <p className="text-sm text-ink-soft">Cambiar el modo no borra el historial. Antes hay que cerrar las cajas abiertas.</p>
      <FormProblem message={problem} />
      <button
        type="button"
        disabled={busy || mode === status.mode}
        onClick={() => void save()}
        className="h-14 w-full rounded-xl bg-sign font-display text-base font-semibold text-on-sign disabled:opacity-50"
      >
        {busy ? "Guardando" : `Usar ${chosen?.label.toLowerCase() ?? ""}`}
      </button>

      {status.mode === "MULTIPLE" && (
        <section aria-label="Cajas de esta sucursal" className="space-y-2 border-t border-rule pt-4">
          <h3 className="font-semibold">Cajas de esta sucursal</h3>
          <ul className="text-sm text-ink-mid">
            {status.registers.map((register) => (
              <li key={register.id}>
                {register.name}
                {register.openSessionId ? ` · abierta por ${register.openedByName ?? "alguien"}` : ""}
              </li>
            ))}
          </ul>
          <div className="flex gap-2">
            <div className="flex-1">
              <TextField label="Nueva caja" value={registerName} onChange={(event) => setRegisterName(event.target.value)} maxLength={40} placeholder="Ej.: Caja 2" />
            </div>
            <button type="button" disabled={busy || !registerName.trim()} onClick={() => void addRegister()} className="mt-6 h-12 rounded-lg bg-ink px-4 font-semibold text-counter disabled:opacity-40">
              Crear
            </button>
          </div>
        </section>
      )}
    </div>
  );
}

/** A sale or a debt payment by Yape or Plin that nobody saw arrive yet. */
interface PendingWallet {
  key: string;
  title: string;
  method: WalletPending["method"];
  amountCents: number;
  at: string;
  byName?: string;
  review: (received: boolean, note?: string) => Promise<unknown>;
}

function pendingWallets(businessId: string, sales: WalletPending[], credits: CreditWalletPending[]): PendingWallet[] {
  return [
    ...sales.map((wallet) => ({
      key: `sale-${wallet.saleId}`,
      title: wallet.code,
      method: wallet.method,
      amountCents: wallet.amountCents,
      at: wallet.soldAt,
      byName: wallet.soldByName,
      review: (received: boolean, note?: string) => api.reviewWallet(businessId, wallet.saleId, received, note),
    })),
    ...credits.map((wallet) => ({
      key: `credit-${wallet.movementId}`,
      title: `Abono de ${wallet.customerName}`,
      method: wallet.method,
      amountCents: wallet.amountCents,
      at: wallet.recordedAt,
      byName: wallet.recordedByName,
      review: (received: boolean, note?: string) => api.reviewCreditWallet(businessId, wallet.movementId, received, note),
    })),
  ].sort((first, second) => first.at.localeCompare(second.at));
}

function WalletReviews({ wallets, onReviewed }: { wallets: PendingWallet[]; onReviewed: () => void }) {
  const [missing, setMissing] = useState<string | null>(null);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState<string | null>(null);
  const [problem, setProblem] = useState<string | null>(null);

  if (wallets.length === 0) return null;

  const review = async (wallet: PendingWallet, received: boolean, why?: string) => {
    setBusy(wallet.key);
    setProblem(null);
    try {
      await wallet.review(received, why);
      setMissing(null);
      setNote("");
      onReviewed();
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(null);
    }
  };

  return (
    <section aria-label="Pagos por confirmar" className="mt-8">
      <h2 className="font-display text-[15px] font-semibold text-ink">Pagos por confirmar</h2>
      <p className="text-sm text-ink-soft">Revisa en el celular que recibe el dinero si cada pago llegó. Si un abono no llegó, la deuda del cliente vuelve a subir.</p>
      <ul className="mt-2 divide-y divide-rule">
        {wallets.map((wallet) => (
          <li key={wallet.key} className="py-3">
            <div className="flex items-baseline justify-between gap-3">
              <p className="inline-flex min-w-0 items-center gap-2 font-semibold">
                <Smartphone className="size-4 shrink-0" aria-hidden />
                <span className="min-w-0 break-words">
                  {methodLabel(wallet.method)} · {wallet.title}
                </span>
              </p>
              <p className="shrink-0 font-display text-2xl font-semibold tabular">{formatMoney(wallet.amountCents)}</p>
            </div>
            <p className="text-sm text-ink-soft">
              {dayAndTime.format(new Date(wallet.at))}
              {wallet.byName ? ` · ${wallet.byName}` : ""}
            </p>
            {missing === wallet.key ? (
              <form
                className="mt-2 flex flex-wrap items-end gap-2"
                onSubmit={(event) => {
                  event.preventDefault();
                  if (note.trim()) void review(wallet, false, note.trim());
                }}
              >
                <div className="min-w-48 flex-1">
                  <TextField label="¿Qué pasó con este pago?" value={note} onChange={(event) => setNote(event.target.value)} maxLength={200} autoFocus />
                </div>
                <button type="submit" disabled={!note.trim() || busy !== null} className="h-12 rounded-lg bg-ink px-4 font-semibold text-counter disabled:opacity-40">
                  Guardar
                </button>
              </form>
            ) : (
              <div className="mt-2 flex flex-wrap gap-2">
                <button
                  type="button"
                  disabled={busy !== null}
                  onClick={() => void review(wallet, true)}
                  className="h-11 rounded-lg bg-ink px-4 font-semibold text-counter disabled:opacity-40"
                >
                  Llegó
                </button>
                <button
                  type="button"
                  disabled={busy !== null}
                  onClick={() => setMissing(wallet.key)}
                  className="h-11 rounded-lg border border-rule-strong px-4 font-semibold disabled:opacity-40"
                >
                  No llegó
                </button>
              </div>
            )}
          </li>
        ))}
      </ul>
      <FormProblem message={problem} />
    </section>
  );
}

/** How every counter of the business sells. The rules for lots, serials and expiry never change here. */
function SaleSettingsForm({ businessId, onSaved }: { businessId: string; onSaved: () => void }) {
  const [settings, setSettings] = useState<SaleSettings | null>(null);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    api.saleSettings(businessId).then(
      (current) => {
        if (active) setSettings(current);
      },
      (reason: unknown) => {
        if (active) setProblem(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  if (!settings) return problem ? <div className="px-5 py-4"><FormProblem message={problem} /></div> : <LoaderCircle className="m-8 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;

  return (
    <form
      className="space-y-5 px-5 py-4"
      onSubmit={async (event) => {
        event.preventDefault();
        setBusy(true);
        setProblem(null);
        try {
          await api.changeSaleSettings(businessId, settings);
          onSaved();
        } catch (reason) {
          setProblem(errorMessage(reason));
        } finally {
          setBusy(false);
        }
      }}
    >
      <label className="flex cursor-pointer items-start gap-3">
        <input
          type="checkbox"
          checked={settings.allowSaleWithoutStock}
          onChange={(event) => setSettings({ ...settings, allowSaleWithoutStock: event.target.checked })}
          className="mt-0.5 size-5 shrink-0 accent-[var(--sign)]"
        />
        <span>
          <span className="block font-semibold">Vender aunque el sistema no tenga stock</span>
          <span className="block text-sm text-ink-soft">
            Se avisa al vender y lo vendido de más queda por regularizar. Lo que lleva lote, serie o está vencido nunca se vende sin stock.
          </span>
        </span>
      </label>
      <label className="flex cursor-pointer items-start gap-3">
        <input
          type="checkbox"
          checked={settings.allowOfflineSale}
          onChange={(event) => setSettings({ ...settings, allowOfflineSale: event.target.checked })}
          className="mt-0.5 size-5 shrink-0 accent-[var(--sign)]"
        />
        <span>
          <span className="block font-semibold">Seguir vendiendo si se va el internet</span>
          <span className="block text-sm text-ink-soft">
            Las ventas se guardan en el equipo y suben solas al volver la conexión. Sin internet no se fía y Yape o Plin quedan por confirmar.
          </span>
        </span>
      </label>
      <Chips
        legend="Medio de pago que viene marcado al cobrar"
        options={PAYMENT_METHODS.map((option) => ({ value: option.id, label: option.label }))}
        value={settings.defaultPaymentMethod}
        onChange={(method) => setSettings({ ...settings, defaultPaymentMethod: method })}
      />
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        Guardar
      </PrimaryButton>
    </form>
  );
}
