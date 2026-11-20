"use client";

import { ChevronLeft, ChevronRight, LoaderCircle, Settings2 } from "lucide-react";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { Chips, FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { Sheet } from "@/components/sheet";
import { methodLabel, PAYMENT_METHODS } from "@/domain/counter";
import { addDays } from "@/domain/layaways";
import { periodRange, previousPeriod, type CommissionPeriod } from "@/domain/commissions";
import { formatDate, todayInPeru } from "@/domain/inventory";
import { formatMoney, parseMoney } from "@/domain/money";
import {
  api,
  errorMessage,
  newIdempotencyKey,
  type Branch,
  type CommissionDetail,
  type CommissionSettings,
  type CommissionSummary,
  type MyAccess,
  type PaymentMethod,
  type Permission,
} from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";

const PERIODS: { value: CommissionPeriod; label: string }[] = [
  { value: "DAY", label: "Día" },
  { value: "WEEK", label: "Semana" },
  { value: "FORTNIGHT", label: "Quincena" },
  { value: "MONTH", label: "Mes" },
];
const dayAndTime = new Intl.DateTimeFormat("es-PE", { dateStyle: "medium", timeStyle: "short", timeZone: "America/Lima" });

export function CommissionsScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Commissions key={business.id} businessId={business.id} />}
    </div>
  );
}

interface Place {
  access: MyAccess;
  branches: Branch[];
  enabled: boolean;
  settings: CommissionSettings | null;
  me: string;
}

function Commissions({ businessId }: { businessId: string }) {
  const [place, setPlace] = useState<Place | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [period, setPeriod] = useState<CommissionPeriod>("WEEK");
  const [anchor, setAnchor] = useState(todayInPeru);
  const [summary, setSummary] = useState<{ key: string; data: CommissionSummary } | null>(null);
  const [revision, setRevision] = useState(0);
  const [opened, setOpened] = useState<string | null>(null);
  const [adjusting, setAdjusting] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId), api.capabilities(businessId), api.me()]).then(
      async ([access, branches, capabilities, me]) => {
        const enabled = capabilities.enabled.includes("STAFF_COMMISSIONS");
        const manages = access.owner || "COMMISSION_MANAGE" in access.permissions;
        const settings = enabled && manages ? await api.commissionSettings(businessId).catch(() => null) : null;
        if (!active) return;
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        setPlace({ access, branches: allowed, enabled, settings, me: me.person.id });
        if (settings) setPeriod(settings.period);
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const range = periodRange(period, anchor);
  const key = `${range.from}|${range.to}|${revision}`;
  useEffect(() => {
    if (!place?.enabled) return;
    let active = true;
    api.commissions(businessId, range.from, range.to).then(
      (data) => {
        if (active) setSummary({ key, data });
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, place?.enabled, range.from, range.to, key]);

  useEffect(() => {
    if (!notice) return;
    const id = window.setTimeout(() => setNotice(null), 3200);
    return () => window.clearTimeout(id);
  }, [notice]);

  if (failure) return <main className="mx-auto max-w-3xl px-4 py-8"><FormProblem message={failure} /></main>;
  if (!place) return <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;
  if (!place.enabled) {
    return (
      <main className="grid min-h-[60dvh] place-items-center px-4 text-center">
        <div>
          <p className="font-display text-2xl font-semibold tracking-tight">Sin comisiones</p>
          <p className="mx-auto mt-2 max-w-sm text-ink-mid">Tu negocio no usa comisiones. Se activan en Productos, en las funciones del negocio.</p>
        </div>
      </main>
    );
  }
  const can = (permission: Permission) => place.access.owner || permission in place.access.permissions;
  const seesEveryone = can("COMMISSION_VIEW") || can("COMMISSION_MANAGE");
  const shown = summary?.key === key ? summary.data : null;
  const mine = shown?.people.find((person) => person.personId === place.me);
  const today = todayInPeru();
  const isCurrent = range.from <= today && today <= range.to;

  return (
    <main className="mx-auto w-full max-w-5xl px-4 py-6 sm:px-10 sm:py-10">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="font-mono text-[11px] tracking-[0.12em] text-ink-faint uppercase">Personas</p>
          <h1 className="mt-1 font-display text-[1.75rem] leading-tight font-semibold sm:text-[2rem]">Comisiones</h1>
        </div>
        {can("COMMISSION_MANAGE") && place.settings && (
          <button type="button" onClick={() => setAdjusting(true)} className="inline-flex h-11 items-center gap-2 rounded-xl border border-rule-strong px-3 font-semibold">
            <Settings2 className="size-4" aria-hidden />
            Cómo se calculan
          </button>
        )}
      </div>

      <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-y border-rule py-2">
        <div className="flex items-center gap-1">
          <button type="button" aria-label="Período anterior" onClick={() => setAnchor(previousPeriod(range.from))} className="grid size-11 place-items-center rounded-lg hover:bg-shelf">
            <ChevronLeft className="size-5" aria-hidden />
          </button>
          <span className="min-w-36 text-center font-semibold">{range.label === "Hoy" && !isCurrent ? formatDate(range.from) : range.label}</span>
          <button
            type="button"
            aria-label="Período siguiente"
            disabled={isCurrent}
            onClick={() => setAnchor(addDays(range.to, 1))}
            className="grid size-11 place-items-center rounded-lg hover:bg-shelf disabled:opacity-30"
          >
            <ChevronRight className="size-5" aria-hidden />
          </button>
        </div>
        <div role="group" aria-label="Período" className="flex gap-1">
          {PERIODS.map((option) => (
            <button
              key={option.value}
              type="button"
              aria-pressed={period === option.value}
              onClick={() => {
                setPeriod(option.value);
                setAnchor(today);
              }}
              className={`h-10 rounded-lg px-3 text-sm font-semibold ${period === option.value ? "bg-ink text-counter" : "text-ink-mid hover:bg-shelf"}`}
            >
              {option.label}
            </button>
          ))}
        </div>
      </div>

      {notice && (
        <p role="status" className="mt-3 rounded-lg bg-stamp-wash px-3 py-2 font-semibold text-paper-stamp">
          {notice}
        </p>
      )}

      {!shown ? (
        <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />
      ) : seesEveryone ? (
        <Everyone summary={shown} onOpen={setOpened} />
      ) : (
        <Mine businessId={businessId} personId={place.me} from={range.from} to={range.to} earned={mine?.earnedCents ?? 0} owed={mine?.owedCents ?? 0} />
      )}

      <Sheet open={opened !== null} title="Comisiones" onClose={() => setOpened(null)}>
        {opened && shown && (
          <PersonCard
            key={`${opened}-${key}`}
            businessId={businessId}
            personId={opened}
            from={range.from}
            to={range.to}
            canPay={shown.canManage && shown.recordPayments}
            branches={place.branches}
            onPaid={(message) => {
              setNotice(message);
              setRevision((value) => value + 1);
            }}
          />
        )}
      </Sheet>

      <Sheet open={adjusting} title="Cómo se calculan" onClose={() => setAdjusting(false)}>
        {adjusting && place.settings && (
          <SettingsForm
            businessId={businessId}
            settings={place.settings}
            onSaved={(settings) => {
              setPlace({ ...place, settings });
              setPeriod(settings.period);
              setAnchor(today);
              setAdjusting(false);
              setNotice("Ajustes guardados. Valen para las próximas ventas.");
            }}
          />
        )}
      </Sheet>
    </main>
  );
}

function Everyone({ summary, onOpen }: { summary: CommissionSummary; onOpen: (personId: string) => void }) {
  const earned = summary.people.reduce((sum, person) => sum + person.earnedCents, 0);
  const owed = summary.people.reduce((sum, person) => sum + person.owedCents, 0);
  if (summary.people.length === 0) {
    return (
      <div className="py-12 text-center">
        <p className="font-semibold">Aún no hay comisiones en este período</p>
        <p className="mx-auto mt-1 max-w-sm text-ink-mid">Pon la comisión en la ficha de cada servicio o producto. Se calcula sola en cada venta.</p>
      </div>
    );
  }
  return (
    <section aria-label="Comisiones del equipo" className="mt-4">
      <div className="grid grid-cols-2 gap-4 pb-3">
        <div>
          <p className="text-sm text-ink-soft">Ganado en el período</p>
          <p className="font-display text-[2rem] leading-none font-semibold">{formatMoney(earned)}</p>
        </div>
        {summary.recordPayments && (
          <div>
            <p className="text-sm text-ink-soft">Por pagar en total</p>
            <p className={`font-display text-[2rem] leading-none font-semibold ${owed > 0 ? "text-warn" : ""}`}>{formatMoney(owed)}</p>
          </div>
        )}
      </div>
      <ul className="divide-y divide-rule border-t border-rule">
        {summary.people.map((person) => (
          <li key={person.personId}>
            <button
              type="button"
              onClick={() => onOpen(person.personId)}
              className="grid min-h-16 w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 py-2 text-left transition-colors hover:bg-shelf sm:px-2"
            >
              <span className="min-w-0">
                <span className="block truncate font-semibold">{person.name}</span>
                <span className="block text-sm text-ink-soft">
                  {person.count === 1 ? "1 atención" : `${person.count} atenciones`}
                  {summary.recordPayments && person.owedCents > 0 ? ` · le debes ${formatMoney(person.owedCents)}` : ""}
                </span>
              </span>
              <span className="font-display text-2xl leading-none font-semibold tabular">{formatMoney(person.earnedCents)}</span>
            </button>
          </li>
        ))}
      </ul>
    </section>
  );
}

function useDetail(businessId: string, personId: string, from: string, to: string) {
  const [detail, setDetail] = useState<CommissionDetail | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  useEffect(() => {
    let active = true;
    api.commissionDetail(businessId, personId, from, to).then(
      (loaded) => {
        if (active) setDetail(loaded);
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, personId, from, to]);
  return { detail, failure };
}

function Mine({ businessId, personId, from, to, earned, owed }: { businessId: string; personId: string; from: string; to: string; earned: number; owed: number }) {
  const { detail, failure } = useDetail(businessId, personId, from, to);
  return (
    <section aria-label="Mis comisiones" className="mt-4">
      <p className="text-sm text-ink-soft">Llevas ganado</p>
      <p className="font-display text-[3rem] leading-none font-semibold">{formatMoney(earned)}</p>
      {owed > 0 && <p className="mt-1 font-semibold text-ink-mid">Por cobrar: {formatMoney(owed)}</p>}
      <FormProblem message={failure} />
      {detail && <Entries detail={detail} />}
    </section>
  );
}

function Entries({ detail }: { detail: CommissionDetail }) {
  if (detail.entries.length === 0 && detail.payments.length === 0) {
    return <p className="py-8 text-center text-ink-mid">Nada en este período.</p>;
  }
  return (
    <div className="mt-4 space-y-4">
      {detail.entries.length > 0 && (
        <section aria-label="Atenciones">
          <h3 className="font-semibold">Atenciones</h3>
          <ul className="mt-1 divide-y divide-rule text-sm">
            {detail.entries.map((entry) => (
              <li key={entry.id} className="flex justify-between gap-3 py-2">
                <span className="min-w-0">
                  <span className="block font-semibold break-words">
                    {entry.productName}
                    {entry.returned ? " · devuelto" : ""}
                  </span>
                  <span className="block text-ink-soft">
                    {dayAndTime.format(new Date(entry.recordedAt))} · <span className="whitespace-nowrap">{entry.saleCode}</span> ·{" "}
                    {entry.kind === "PERCENT" ? `${String(entry.percent).replace(".", ",")} % de ${formatMoney(entry.baseCents)}` : "monto fijo"}
                  </span>
                </span>
                <span className={`shrink-0 font-semibold tabular ${entry.amountCents < 0 ? "text-danger" : ""}`}>
                  {entry.amountCents < 0 ? `− ${formatMoney(-entry.amountCents)}` : formatMoney(entry.amountCents)}
                </span>
              </li>
            ))}
          </ul>
        </section>
      )}
      {detail.payments.length > 0 && (
        <section aria-label="Pagos recibidos">
          <h3 className="font-semibold">Pagos</h3>
          <ul className="mt-1 divide-y divide-rule text-sm">
            {detail.payments.map((payment) => (
              <li key={payment.id} className="flex justify-between gap-3 py-2">
                <span className="min-w-0 text-ink-soft">
                  {dayAndTime.format(new Date(payment.paidAt))} · {methodLabel(payment.method as PaymentMethod)}
                  {payment.paidByName ? ` · ${payment.paidByName}` : ""}
                  {payment.note ? ` · ${payment.note}` : ""}
                </span>
                <span className="shrink-0 font-semibold tabular">{formatMoney(payment.amountCents)}</span>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}

interface PersonCardProps {
  businessId: string;
  personId: string;
  from: string;
  to: string;
  canPay: boolean;
  branches: Branch[];
  onPaid: (message: string) => void;
}

function PersonCard({ businessId, personId, from, to, canPay, branches, onPaid }: PersonCardProps) {
  const { detail, failure } = useDetail(businessId, personId, from, to);
  const [paying, setPaying] = useState(false);
  if (failure) return <div className="p-4"><FormProblem message={failure} /></div>;
  if (!detail) return <LoaderCircle className="m-8 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;
  return (
    <div className="space-y-4 p-4">
      <p className="font-display text-3xl leading-tight font-semibold">{detail.name}</p>
      <dl className="grid grid-cols-3 gap-2 rounded-xl bg-shelf p-3 text-sm">
        <div>
          <dt className="text-ink-soft">Ganado</dt>
          <dd className="font-display text-2xl font-semibold tabular">{formatMoney(detail.earnedCents)}</dd>
        </div>
        <div>
          <dt className="text-ink-soft">Pagado</dt>
          <dd className="font-display text-2xl font-semibold tabular">{formatMoney(detail.paidCents)}</dd>
        </div>
        <div>
          <dt className="text-ink-soft">Le debes</dt>
          <dd className={`font-display text-2xl font-semibold tabular ${detail.owedCents > 0 ? "text-warn" : ""}`}>{formatMoney(detail.owedCents)}</dd>
        </div>
      </dl>
      {canPay && detail.owedCents > 0 && !paying && (
        <button type="button" onClick={() => setPaying(true)} className="h-12 w-full rounded-xl bg-ink font-semibold text-counter">
          Pagar comisión
        </button>
      )}
      {paying && <PayForm businessId={businessId} detail={detail} branches={branches} onCancel={() => setPaying(false)} onPaid={onPaid} />}
      <Entries detail={detail} />
    </div>
  );
}

function PayForm({ businessId, detail, branches, onCancel, onPaid }: { businessId: string; detail: CommissionDetail; branches: Branch[]; onCancel: () => void; onPaid: (message: string) => void }) {
  const [amount, setAmount] = useState((detail.owedCents / 100).toFixed(2));
  const [method, setMethod] = useState<PaymentMethod>("CASH");
  const [branchId, setBranchId] = useState((branches.find((branch) => branch.main) ?? branches[0])?.id ?? "");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  return (
    <form
      aria-label="Pagar comisión"
      className="space-y-3 rounded-xl border border-rule bg-shelf-raised shadow-lift p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        const cents = parseMoney(amount);
        if (cents === null || cents <= 0) return setProblem("Escribe el monto a pagar.");
        if (cents > detail.owedCents) return setProblem(`Se le debe ${formatMoney(detail.owedCents)}.`);
        setBusy(true);
        setProblem(null);
        try {
          await api.payCommission(businessId, { personId: detail.personId, branchId, method, amountCents: cents, note: note.trim() || undefined }, key);
          onPaid(`Pagaste ${formatMoney(cents)} a ${detail.name}.`);
        } catch (failure) {
          setProblem(errorMessage(failure));
        } finally {
          setBusy(false);
        }
      }}
    >
      <TextField label="Monto (S/)" inputMode="decimal" value={amount} onChange={(event) => setAmount(event.target.value)} />
      <Chips legend="¿Cómo le pagas?" options={PAYMENT_METHODS.map((option) => ({ value: option.id, label: option.label }))} value={method} onChange={setMethod} />
      {method === "CASH" && <p className="text-sm text-ink-soft">El efectivo sale de la caja.</p>}
      {branches.length > 1 && (
        <label className="block text-sm font-semibold">
          Sucursal
          <select value={branchId} onChange={(event) => setBranchId(event.target.value)} className="mt-1 block h-12 w-full rounded-lg border border-rule-strong bg-shelf-raised px-3 font-normal">
            {branches.map((branch) => (
              <option key={branch.id} value={branch.id}>
                {branch.name}
              </option>
            ))}
          </select>
        </label>
      )}
      <TextField label="Nota (opcional)" value={note} onChange={(event) => setNote(event.target.value)} maxLength={200} />
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Pagando">
        Pagar
      </PrimaryButton>
      <button type="button" onClick={onCancel} className="h-11 w-full font-semibold underline underline-offset-4">
        Volver
      </button>
    </form>
  );
}

function SettingsForm({ businessId, settings, onSaved }: { businessId: string; settings: CommissionSettings; onSaved: (settings: CommissionSettings) => void }) {
  const [draft, setDraft] = useState(settings);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  return (
    <form
      aria-label="Cómo se calculan las comisiones"
      className="space-y-5 p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        setBusy(true);
        setProblem(null);
        try {
          await api.changeCommissionSettings(businessId, draft);
          onSaved(draft);
        } catch (failure) {
          setProblem(errorMessage(failure));
        } finally {
          setBusy(false);
        }
      }}
    >
      <Chips
        legend="Si hubo descuento, la comisión sale de"
        options={[
          { value: "CHARGED", label: "Lo cobrado" },
          { value: "LIST", label: "El precio normal" },
        ]}
        value={draft.base}
        onChange={(base) => setDraft({ ...draft, base })}
      />
      <Chips
        legend="Un producto que vendió otra persona es comisión de"
        options={[
          { value: "ATTENDANT", label: "Quien atendió" },
          { value: "SELLER", label: "Quien cobró" },
        ]}
        value={draft.productGoesTo}
        onChange={(productGoesTo) => setDraft({ ...draft, productGoesTo })}
      />
      <Chips
        legend="Las revisas y pagas cada"
        options={PERIODS.map((option) => ({ value: option.value, label: option.label }))}
        value={draft.period}
        onChange={(period) => setDraft({ ...draft, period })}
      />
      <Chips
        legend="Registrar los pagos"
        options={[
          { value: "yes", label: "Sí, y el efectivo sale de caja" },
          { value: "no", label: "No, solo ver el cálculo" },
        ]}
        value={draft.recordPayments ? "yes" : "no"}
        onChange={(choice) => setDraft({ ...draft, recordPayments: choice === "yes" })}
      />
      <p className="text-sm text-ink-soft">Los cambios valen para las próximas ventas. Lo ya ganado no cambia.</p>
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        Guardar
      </PrimaryButton>
    </form>
  );
}
