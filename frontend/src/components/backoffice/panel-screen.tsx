"use client";

import { ArrowLeft, Search } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState, type FormEvent, type ReactNode } from "react";
import {
  Chips,
  FormProblem,
  TextField,
  controlClass,
} from "@/components/inventory/controls";
import { Loading, Section, Unavailable } from "@/components/ui/page";
import { formatDate, todayInPeru } from "@/domain/inventory";
import { formatMoney, parseMoney } from "@/domain/money";
import {
  METHOD_LABELS,
  STATUS_LABELS,
  STATUS_TONES,
  type Status,
} from "@/domain/subscription";
import {
  api,
  ApiError,
  errorMessage,
  type PanelBusiness,
  type PanelBusinessDetail,
  type PlatformOverview,
  type PlatformSettings,
} from "@/lib/api";

const EXTRA_LABELS: Record<string, string> = {
  ELECTRONIC_INVOICING: "Facturación electrónica",
  SUNAT_CHECK: "Comparar con SUNAT (SIRE)",
  WHOLESALE: "Precios por mayor y proformas",
};

type Tab = "overview" | "businesses" | "settings";
const TABS: { value: Tab; label: string }[] = [
  { value: "overview", label: "Resumen" },
  { value: "businesses", label: "Negocios" },
  { value: "settings", label: "Ajustes" },
];

/** The internal panel: only for the people who run the platform. Anyone else sees that it does not exist. */
export function PanelScreen({ businessId }: { businessId: string | null }) {
  const router = useRouter();
  const [tab, setTab] = useState<Tab>("overview");
  const [overview, setOverview] = useState<PlatformOverview | null>(null);
  const [denied, setDenied] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    api.panelOverview().then(
      (value) => active && setOverview(value),
      (error: unknown) =>
        active &&
        setDenied(
          error instanceof ApiError && error.status === 404
            ? ""
            : errorMessage(error),
        ),
    );
    return () => {
      active = false;
    };
  }, []);

  if (denied !== null) {
    return denied === "" ? (
      <Unavailable
        title="Página no encontrada"
        detail="Esta dirección no existe."
      />
    ) : (
      <Frame>
        <FormProblem message={denied} />
      </Frame>
    );
  }
  if (!overview)
    return (
      <Frame>
        <Loading />
      </Frame>
    );
  const open = (id: string | null) =>
    router.push(id ? `/panel?negocio=${id}` : "/panel");

  if (businessId) {
    return (
      <Frame>
        <button
          type="button"
          onClick={() => open(null)}
          className="inline-flex items-center gap-1.5 text-sm text-ink-soft hover:text-ink"
        >
          <ArrowLeft className="size-4" aria-hidden /> Todos los negocios
        </button>
        <Detail key={businessId} businessId={businessId} />
      </Frame>
    );
  }
  return (
    <Frame>
      <nav
        aria-label="Secciones del panel"
        className="flex gap-1 border-b border-rule"
      >
        {TABS.map((item) => (
          <button
            key={item.value}
            type="button"
            aria-current={tab === item.value ? "page" : undefined}
            onClick={() => setTab(item.value)}
            className={`-mb-px border-b-2 px-3 py-2.5 text-sm font-medium ${tab === item.value ? "border-sign text-ink" : "border-transparent text-ink-soft hover:text-ink"}`}
          >
            {item.label}
          </button>
        ))}
      </nav>
      <div className="mt-8">
        {tab === "overview" && <Overview overview={overview} onOpen={open} />}
        {tab === "businesses" && <Businesses onOpen={open} />}
        {tab === "settings" && <Settings />}
      </div>
    </Frame>
  );
}

function Frame({ children }: { children: ReactNode }) {
  return (
    <div className="min-h-dvh">
      <header className="border-b border-rule bg-counter">
        <div className="mx-auto flex h-14 max-w-6xl items-center justify-between px-4 sm:px-10">
          <p className="font-display font-semibold">
            Panel interno{" "}
            <span className="ml-2 font-mono text-[11px] tracking-[0.12em] text-ink-faint uppercase">
              Plataforma
            </span>
          </p>
          <Link href="/" className="text-sm text-ink-soft hover:text-ink">
            Ir a mi negocio
          </Link>
        </div>
      </header>
      <main className="mx-auto w-full max-w-6xl px-4 py-6 sm:px-10 sm:py-10">
        {children}
      </main>
    </div>
  );
}

function StatusPill({ status }: { status: Status }) {
  const tone = STATUS_TONES[status];
  const look =
    tone === "danger"
      ? "bg-danger/10 text-danger"
      : tone === "warn"
        ? "bg-warn-wash text-ink"
        : "bg-well text-ink-mid";
  return (
    <span
      className={`inline-flex rounded-md px-2 py-0.5 text-[12px] font-semibold whitespace-nowrap ${look}`}
    >
      {STATUS_LABELS[status]}
    </span>
  );
}

function Figure({
  label,
  value,
  note,
}: {
  label: string;
  value: string;
  note?: string;
}) {
  return (
    <div className="min-w-0 border-l border-rule pl-4">
      <p className="text-[13px] text-ink-soft">{label}</p>
      <p className="mt-1 font-display text-2xl font-semibold tabular-nums">
        {value}
      </p>
      {note && <p className="mt-0.5 text-[12px] text-ink-faint">{note}</p>}
    </div>
  );
}

function Overview({
  overview,
  onOpen,
}: {
  overview: PlatformOverview;
  onOpen: (id: string) => void;
}) {
  const count = (status: Status) => overview.byStatus[status] ?? 0;
  const toCollect = count("DUE_SOON") + count("GRACE") + count("OVERDUE");
  return (
    <div className="space-y-12">
      <section
        aria-label="Cifras"
        className="grid grid-cols-2 gap-x-6 gap-y-8 lg:grid-cols-4"
      >
        <Figure
          label="Negocios"
          value={String(overview.businesses)}
          note={`${overview.newThisMonth} nuevos este mes`}
        />
        <Figure
          label="Ingreso mensual esperado"
          value={formatMoney(overview.expectedMonthlyCents)}
          note="De los que pagan"
        />
        <Figure
          label="Cobrado este mes"
          value={formatMoney(overview.collectedThisMonthCents)}
        />
        <Figure
          label="Por cobrar"
          value={String(toCollect)}
          note={`${count("TRIAL")} en prueba · ${count("SUSPENDED")} suspendidos`}
        />
      </section>
      <Section
        title="Necesitan atención"
        note={
          overview.needAttention.length
            ? "Por vencer, en gracia o vencidos; primero los más atrasados."
            : "Todos están al día."
        }
      >
        {overview.needAttention.length > 0 && (
          <BusinessList businesses={overview.needAttention} onOpen={onOpen} />
        )}
      </Section>
    </div>
  );
}

function BusinessList({
  businesses,
  onOpen,
}: {
  businesses: PanelBusiness[];
  onOpen: (id: string) => void;
}) {
  return (
    <ul className="divide-y divide-rule border-y border-rule">
      {businesses.map((item) => (
        <li key={item.id}>
          <button
            type="button"
            onClick={() => onOpen(item.id)}
            className="grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 gap-y-1 px-1 py-3 text-left hover:bg-well sm:grid-cols-[minmax(0,1.4fr)_minmax(0,1fr)_auto_auto]"
          >
            <span className="min-w-0">
              <span className="block truncate font-medium">
                {item.tradeName}
              </span>
              <span className="block truncate text-[13px] text-ink-soft">
                {item.ownerName ?? "Sin dueño"} · {item.ownerPhone ?? "—"}
              </span>
            </span>
            <span className="hidden text-[13px] text-ink-mid sm:block">
              {item.status === "TRIAL" ? "Prueba hasta" : "Cubierto hasta"}{" "}
              {formatDate(item.coveredUntil)}
            </span>
            <span className="hidden font-medium tabular-nums sm:block">
              {formatMoney(item.priceCents)}
            </span>
            <StatusPill status={item.status as Status} />
          </button>
        </li>
      ))}
    </ul>
  );
}

function Businesses({ onOpen }: { onOpen: (id: string) => void }) {
  const [query, setQuery] = useState("");
  const [status, setStatus] = useState<Status | "ALL">("ALL");
  const [found, setFound] = useState<{
    key: string;
    list: PanelBusiness[];
  } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const key = `${query.trim()}|${status}`;

  useEffect(() => {
    let active = true;
    const timer = window.setTimeout(() => {
      api.panelBusinesses(query.trim(), status === "ALL" ? null : status).then(
        (list) => active && setFound({ key, list }),
        (error: unknown) => active && setFailure(errorMessage(error)),
      );
    }, 200);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [key, query, status]);

  return (
    <div className="space-y-5">
      <div className="relative max-w-md">
        <Search
          className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-faint"
          aria-hidden
        />
        <input
          aria-label="Buscar negocio, dueño o celular"
          placeholder="Buscar negocio, dueño o celular"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          className={`${controlClass} pl-9`}
        />
      </div>
      <Chips
        legend="Estado"
        value={status}
        onChange={setStatus}
        options={[
          { value: "ALL" as const, label: "Todos" },
          ...(Object.keys(STATUS_LABELS) as Status[]).map((value) => ({
            value,
            label: STATUS_LABELS[value],
          })),
        ]}
      />
      <FormProblem message={failure} />
      {!found ? (
        <Loading shape="list" />
      ) : found.list.length === 0 ? (
        <p className="text-ink-soft">Ningún negocio coincide.</p>
      ) : (
        <BusinessList businesses={found.list} onOpen={onOpen} />
      )}
    </div>
  );
}

function Detail({ businessId }: { businessId: string }) {
  const [detail, setDetail] = useState<PanelBusinessDetail | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    api.panelBusiness(businessId).then(
      (value) => active && setDetail(value),
      (error: unknown) => active && setFailure(errorMessage(error)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const run = async (
    work: () => Promise<PanelBusinessDetail>,
    done: string,
  ) => {
    setFailure(null);
    setNotice(null);
    try {
      setDetail(await work());
      setNotice(done);
      return true;
    } catch (error) {
      setFailure(errorMessage(error));
      return false;
    }
  };

  if (!detail)
    return failure ? (
      <div className="mt-6">
        <FormProblem message={failure} />
      </div>
    ) : (
      <Loading />
    );
  const business = detail.business;
  const status = business.status as Status;
  return (
    <div className="mt-4 space-y-10">
      <header className="flex flex-wrap items-center gap-3">
        <h1 className="font-display text-[1.75rem] leading-tight font-semibold">
          {business.tradeName}
        </h1>
        <StatusPill status={status} />
      </header>
      {notice && (
        <p
          role="status"
          className="rounded-lg bg-well px-3 py-2.5 text-sm font-medium"
        >
          {notice}
        </p>
      )}
      <FormProblem message={failure} />

      <dl className="grid grid-cols-1 gap-x-8 gap-y-3 text-[14px] sm:grid-cols-2 lg:grid-cols-3">
        <Fact label="Dueño" value={business.ownerName ?? "—"} />
        <Fact label="Celular" value={business.ownerPhone ?? "—"} />
        <Fact label="Registrado" value={formatDate(business.createdOn)} />
        <Fact label="Prueba gratis hasta" value={formatDate(detail.trialEnd)} />
        <Fact
          label={status === "TRIAL" ? "Prueba hasta" : "Cubierto hasta"}
          value={formatDate(business.coveredUntil)}
        />
        <Fact
          label="Precio mensual"
          value={`${formatMoney(business.priceCents)}${business.customPrice ? " (acordado)" : ""}`}
        />
        {status === "SUSPENDED" && (
          <Fact
            label="Motivo de la suspensión"
            value={detail.holdReason ?? "—"}
          />
        )}
      </dl>

      <div className="grid gap-10 lg:grid-cols-2">
        <Section
          title="Registrar un pago"
          note="El pago no se puede editar ni borrar. Si te equivocas, avísalo en la nota del negocio."
        >
          <PaymentForm
            priceCents={business.priceCents}
            onPay={(payment) =>
              run(() => api.panelPay(businessId, payment), "Pago registrado.")
            }
          />
        </Section>
        <Section
          title="Pagos"
          note={detail.payments.length ? undefined : "Todavía no hay pagos."}
        >
          {detail.payments.length > 0 && (
            <ul className="divide-y divide-rule border-y border-rule text-[14px]">
              {detail.payments.map((payment) => (
                <li
                  key={payment.id}
                  className="flex items-baseline justify-between gap-4 py-2.5"
                >
                  <span className="min-w-0">
                    <span className="block font-medium">
                      {formatDate(payment.paidOn)} ·{" "}
                      {METHOD_LABELS[payment.method] ?? payment.method}
                      {payment.reference ? ` · Op. ${payment.reference}` : ""}
                    </span>
                    <span className="block text-[12px] text-ink-soft">
                      Cubre hasta {formatDate(payment.coversUntil)} · registró{" "}
                      {payment.recordedBy}
                    </span>
                  </span>
                  <span className="font-medium tabular-nums">
                    {formatMoney(payment.amountCents)}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Section>
      </div>

      <div className="grid gap-10 lg:grid-cols-2">
        <Section title="Precio y nota">
          <TermsForm
            detail={detail}
            onSave={(price, note) =>
              run(
                () => api.panelTerms(businessId, price, note),
                "Precio y nota guardados.",
              )
            }
          />
        </Section>
        <Section
          title="Extras pagados"
          note="Se activan al instante en el negocio."
        >
          <ul className="space-y-2">
            {detail.availableExtras.map((extra) => {
              const on = detail.extras.includes(extra);
              return (
                <li
                  key={extra}
                  className="flex items-center justify-between gap-4 rounded-lg border border-rule px-3 py-2.5"
                >
                  <span className="font-medium">{EXTRA_LABELS[extra] ?? extra}</span>
                  <button
                    type="button"
                    role="switch"
                    aria-checked={on}
                    aria-label={`${EXTRA_LABELS[extra] ?? extra} ${on ? "activado" : "desactivado"}`}
                    onClick={() =>
                      void run(
                        () => api.panelExtra(businessId, extra, !on),
                        on ? "Extra desactivado." : "Extra activado.",
                      )
                    }
                    className={`relative h-6 w-11 rounded-full transition-colors ${on ? "bg-sign" : "bg-rule-strong"}`}
                  >
                    <span
                      className={`absolute top-0.5 left-0.5 size-5 rounded-full bg-white shadow-sm transition-transform ${on ? "translate-x-5" : "translate-x-0"}`}
                    />
                  </button>
                </li>
              );
            })}
          </ul>
        </Section>
        <Section
          title="Sucursales contratadas"
          note={`Usa ${detail.branchesUsed} de ${detail.branchesAllowed}. Cada negocio trae una incluida.`}
        >
          <BranchesForm
            key={detail.branchesAllowed}
            detail={detail}
            onSave={(branches) => run(() => api.panelBranches(businessId, branches), "Sucursales contratadas guardadas.")}
          />
        </Section>
      </div>

      <Section
        title={status === "SUSPENDED" ? "Reactivar" : "Suspender"}
        note={
          status === "SUSPENDED"
            ? "El equipo vuelve a trabajar con todos sus datos."
            : "El equipo no podrá trabajar hasta que pague o lo reactives. No se borra nada."
        }
      >
        {status === "SUSPENDED" ? (
          <button
            type="button"
            onClick={() =>
              void run(
                () => api.panelRelease(businessId),
                "Negocio reactivado.",
              )
            }
            className="h-11 rounded-lg border border-rule-strong px-4 font-semibold hover:border-ink"
          >
            Reactivar negocio
          </button>
        ) : (
          <HoldForm
            onHold={(reason) =>
              run(
                () => api.panelHold(businessId, reason),
                "Negocio suspendido.",
              )
            }
          />
        )}
      </Section>
    </div>
  );
}

function Fact({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-0">
      <dt className="text-[13px] text-ink-soft">{label}</dt>
      <dd className="truncate font-medium">{value}</dd>
    </div>
  );
}

function PaymentForm({
  priceCents,
  onPay,
}: {
  priceCents: number;
  onPay: (payment: {
    requestId: string;
    amountCents: number;
    method: string;
    paidOn: string;
    months: number;
    reference: string;
  }) => Promise<boolean>;
}) {
  const [amount, setAmount] = useState((priceCents / 100).toFixed(2));
  const [method, setMethod] = useState("YAPE");
  const [months, setMonths] = useState("1");
  const [paidOn, setPaidOn] = useState(todayInPeru);
  const [reference, setReference] = useState("");
  // One id per payment being written, so a double click keeps a single payment.
  const [requestId, setRequestId] = useState(() => crypto.randomUUID());
  const [busy, setBusy] = useState(false);
  const cents = parseMoney(amount);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (cents === null || cents <= 0 || busy) return;
    setBusy(true);
    const saved = await onPay({
      requestId,
      amountCents: cents,
      method,
      paidOn,
      months: Number(months),
      reference,
    });
    setBusy(false);
    if (saved) {
      setRequestId(crypto.randomUUID());
      setReference("");
    }
  };

  return (
    <form onSubmit={submit} className="space-y-4">
      <div className="grid grid-cols-2 gap-3">
        <TextField
          label="Monto (S/)"
          inputMode="decimal"
          value={amount}
          onChange={(event) => setAmount(event.target.value)}
          error={cents === null ? "Escribe un monto." : undefined}
        />
        <TextField
          label="Meses que cubre"
          type="number"
          min={1}
          max={12}
          value={months}
          onChange={(event) => setMonths(event.target.value)}
        />
      </div>
      <Chips
        legend="Medio"
        value={method}
        onChange={setMethod}
        options={Object.entries(METHOD_LABELS).map(([value, label]) => ({
          value,
          label,
        }))}
      />
      <div className="grid grid-cols-2 gap-3">
        <TextField
          label="Fecha del pago"
          type="date"
          value={paidOn}
          max={todayInPeru()}
          onChange={(event) => setPaidOn(event.target.value)}
        />
        <TextField
          label="N.° de operación"
          value={reference}
          maxLength={60}
          onChange={(event) => setReference(event.target.value)}
          hint="Opcional"
        />
      </div>
      <button
        type="submit"
        disabled={busy || cents === null}
        className="h-11 rounded-lg bg-sign px-4 font-semibold text-on-sign hover:bg-sign-pressed disabled:opacity-60"
      >
        {busy ? "Registrando…" : "Registrar pago"}
      </button>
    </form>
  );
}

/** How many branches the business has contracted, never fewer than it already has. */
function BranchesForm({ detail, onSave }: { detail: PanelBusinessDetail; onSave: (branches: number) => Promise<boolean> }) {
  const [text, setText] = useState(String(detail.branchesAllowed));
  const count = Number(text);
  const valid = Number.isInteger(count) && count >= Math.max(1, detail.branchesUsed) && count <= 50;
  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        if (valid) void onSave(count);
      }}
      className="flex flex-wrap items-end gap-3"
    >
      <TextField
        label="Sucursales"
        inputMode="numeric"
        value={text}
        onChange={(event) => setText(event.target.value.replace(/\D/g, ""))}
        hint={`De ${Math.max(1, detail.branchesUsed)} a 50.`}
      />
      <button
        type="submit"
        disabled={!valid || count === detail.branchesAllowed}
        className="h-12 rounded-xl border border-rule-strong px-4 font-semibold hover:border-ink disabled:opacity-50"
      >
        Guardar
      </button>
    </form>
  );
}

function TermsForm({
  detail,
  onSave,
}: {
  detail: PanelBusinessDetail;
  onSave: (priceCents: number | null, note: string) => Promise<boolean>;
}) {
  const [price, setPrice] = useState(
    detail.business.customPrice
      ? (detail.business.priceCents / 100).toFixed(2)
      : "",
  );
  const [note, setNote] = useState(detail.note ?? "");
  const cents = price.trim() === "" ? null : parseMoney(price);
  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        if (price.trim() !== "" && cents === null) return;
        void onSave(cents, note);
      }}
      className="space-y-4"
    >
      <TextField
        label="Precio acordado (S/)"
        inputMode="decimal"
        value={price}
        onChange={(event) => setPrice(event.target.value)}
        hint="Vacío: el precio general de la plataforma."
      />
      <label className="block">
        <span className="block text-sm font-semibold">Nota interna</span>
        <textarea
          value={note}
          maxLength={400}
          rows={3}
          onChange={(event) => setNote(event.target.value)}
          className={`${controlClass} mt-1 h-auto py-2`}
        />
      </label>
      <button
        type="submit"
        className="h-11 rounded-lg border border-rule-strong px-4 font-semibold hover:border-ink"
      >
        Guardar
      </button>
    </form>
  );
}

function HoldForm({
  onHold,
}: {
  onHold: (reason: string) => Promise<boolean>;
}) {
  const [reason, setReason] = useState("");
  const [sure, setSure] = useState(false);
  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        if (!sure) return setSure(true);
        void onHold(reason).then(() => setSure(false));
      }}
      className="flex max-w-xl flex-wrap items-end gap-3"
    >
      <div className="min-w-60 flex-1">
        <TextField
          label="Motivo"
          value={reason}
          maxLength={200}
          onChange={(event) => setReason(event.target.value)}
          placeholder="Ej.: no pagó noviembre"
        />
      </div>
      <button
        type="submit"
        disabled={!reason.trim()}
        className={`h-12 rounded-lg px-4 font-semibold disabled:opacity-50 ${sure ? "bg-danger text-counter" : "border border-danger text-danger"}`}
      >
        {sure ? "Sí, suspender" : "Suspender negocio"}
      </button>
    </form>
  );
}

function Settings() {
  const [settings, setSettings] = useState<PlatformSettings | null>(null);
  const [price, setPrice] = useState("");
  const [failure, setFailure] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    let active = true;
    api.panelSettings().then(
      (value) => {
        if (!active) return;
        setSettings(value);
        setPrice(((value.defaultPriceCents ?? 0) / 100).toFixed(2));
      },
      (error: unknown) => active && setFailure(errorMessage(error)),
    );
    return () => {
      active = false;
    };
  }, []);

  if (!settings)
    return failure ? <FormProblem message={failure} /> : <Loading />;
  const cents = parseMoney(price);
  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (cents === null) return;
    setFailure(null);
    setSaved(false);
    try {
      setSettings(
        await api.savePanelSettings({ ...settings, defaultPriceCents: cents }),
      );
      setSaved(true);
    } catch (error) {
      setFailure(errorMessage(error));
    }
  };
  return (
    <form onSubmit={submit} className="max-w-xl space-y-5">
      <div className="grid grid-cols-3 gap-3">
        <TextField
          label="Días de prueba"
          type="number"
          min={0}
          max={90}
          value={settings.trialDays}
          onChange={(event) =>
            setSettings({ ...settings, trialDays: Number(event.target.value) })
          }
        />
        <TextField
          label="Días de gracia"
          type="number"
          min={0}
          max={60}
          value={settings.graceDays}
          onChange={(event) =>
            setSettings({ ...settings, graceDays: Number(event.target.value) })
          }
        />
        <TextField
          label="Precio general (S/)"
          inputMode="decimal"
          value={price}
          onChange={(event) => setPrice(event.target.value)}
          error={cents === null ? "Escribe un precio." : undefined}
        />
      </div>
      <label className="block">
        <span className="block text-sm font-semibold">Cómo pagar</span>
        <textarea
          value={settings.paymentInstructions}
          maxLength={400}
          rows={3}
          onChange={(event) =>
            setSettings({
              ...settings,
              paymentInstructions: event.target.value,
            })
          }
          className={`${controlClass} mt-1 h-auto py-2`}
        />
        <span className="mt-1 block text-sm text-ink-soft">
          Lo ven los dueños en el aviso de pago. Ej.: «Yape al 987 654 321 a
          nombre de …, y envía la captura por WhatsApp».
        </span>
      </label>
      <FormProblem message={failure} />
      {saved && (
        <p role="status" className="text-sm font-medium">
          Ajustes guardados.
        </p>
      )}
      <button
        type="submit"
        className="h-11 rounded-lg bg-sign px-4 font-semibold text-on-sign hover:bg-sign-pressed"
      >
        Guardar ajustes
      </button>
    </form>
  );
}
