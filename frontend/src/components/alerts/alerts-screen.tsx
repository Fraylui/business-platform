"use client";

import { ArrowRight, BellOff, BellRing, Check, CircleCheck, LoaderCircle } from "lucide-react";
import Link from "next/link";
import { useEffect, useState, type ReactNode } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { BranchPicker, PageHeader } from "@/components/ui/page";
import { ALERT_KINDS, hourText, keyBytes, type AlertKind } from "@/domain/alerts";
import { api, errorMessage, type AlertSettings, type AlertView, type Branch, type MyAccess } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";

export function AlertsScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Alerts key={business.id} businessId={business.id} />}
    </div>
  );
}

function Alerts({ businessId }: { businessId: string }) {
  const [place, setPlace] = useState<{ access: MyAccess; branches: Branch[] } | null>(null);
  const [branchId, setBranchId] = useState<string | null>(null);
  const [list, setList] = useState<{ key: string; alerts: AlertView[]; muted: AlertKind[] } | null>(null);
  const [settings, setSettings] = useState<AlertSettings | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId), api.alertSettings(businessId)]).then(
      ([access, branches, current]) => {
        if (!active) return;
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        setPlace({ access, branches: allowed });
        setBranchId((allowed.find((branch) => branch.main) ?? allowed[0])?.id ?? null);
        setSettings(current);
      },
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  useEffect(() => {
    if (!branchId) return;
    let active = true;
    api.alerts(businessId, branchId).then(
      (found) => active && setList({ key: branchId, alerts: found.alerts, muted: found.muted }),
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, reload]);

  if (failure && !place) return <main className="mx-auto max-w-3xl px-4 py-8"><FormProblem message={failure} /></main>;
  if (!place || !settings) return <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;

  const configure = place.access.owner || "BUSINESS_CONFIGURE" in place.access.permissions;
  const shown = list && list.key === branchId ? list : null;

  return (
    <main className="mx-auto w-full max-w-4xl px-4 py-6 sm:px-10 sm:py-10">
      <PageHeader area="Análisis" title="Avisos" lead="Lo que necesita tu atención, cómo te llega y cuándo.">
        {place.branches.length > 1 && <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />}
      </PageHeader>
      {failure && <div className="mt-4"><FormProblem message={failure} /></div>}

      <Block title="Ahora" note="Cada aviso lleva a la pantalla donde se resuelve.">
        {!shown ? (
          <LoaderCircle className="size-6 animate-spin text-ink-soft" aria-label="Cargando" />
        ) : shown.alerts.length === 0 ? (
          <p className="flex items-center gap-2.5 rounded-xl bg-stamp-wash px-4 py-3.5 text-sm font-medium text-stamp">
            <CircleCheck className="size-4.5 shrink-0" aria-hidden />
            Todo en orden por ahora.
          </p>
        ) : (
          <ul className="divide-y divide-rule-soft overflow-hidden rounded-xl border border-rule bg-shelf-raised">
            {shown.alerts.map((alert) => (
              <li key={alert.kind}>
                <Link href={alert.link} className="group flex items-center gap-3 px-4 py-3 transition-colors hover:bg-shelf">
                  <span className="grid h-7 min-w-7 place-items-center rounded-full bg-warn-wash px-1.5 font-mono text-xs font-semibold text-warn tabular">{alert.count}</span>
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-sm font-medium">{alert.title}</span>
                    {alert.detail && <span className="block truncate text-[13px] text-ink-soft">{alert.detail}</span>}
                  </span>
                  <ArrowRight className="size-4 shrink-0 text-ink-faint transition-transform group-hover:translate-x-0.5 group-hover:text-ink" aria-hidden />
                </Link>
              </li>
            ))}
          </ul>
        )}
      </Block>

      <Block title="En este celular" note="Te avisa aunque el sistema esté cerrado. No muestra montos ni nombres: solo te invita a abrirlo.">
        <PushSwitch />
      </Block>

      <Block title="Lo que tú recibes" note="Apaga los avisos que no te sirven. Solo cambia para ti; el resto del equipo sigue igual.">
        <Mutes
          businessId={businessId}
          muted={shown?.muted ?? null}
          onChanged={() => setReload((count) => count + 1)}
        />
      </Block>

      {configure && (
        <Block title="Reglas del negocio" note="Cuándo salta cada aviso para todo el equipo. Se guarda al cambiar.">
          <Rules
            businessId={businessId}
            settings={settings}
            onSaved={(next) => {
              setSettings(next);
              setReload((count) => count + 1);
            }}
          />
        </Block>
      )}
    </main>
  );
}

function Block({ title, note, children }: { title: string; note: string; children: ReactNode }) {
  const id = `block-${title.replace(/\s+/g, "-").toLowerCase()}`;
  return (
    <section aria-labelledby={id} className="grid gap-5 border-b border-rule py-8 last:border-b-0 md:grid-cols-[minmax(0,15rem)_minmax(0,1fr)] md:gap-10">
      <div>
        <h2 id={id} className="font-display text-base font-semibold">
          {title}
        </h2>
        <p className="mt-1.5 text-sm leading-relaxed text-ink-soft">{note}</p>
      </div>
      <div className="min-w-0">{children}</div>
    </section>
  );
}

function Switch({ label, detail, checked, disabled, onChange }: { label: string; detail?: string; checked: boolean; disabled?: boolean; onChange: (next: boolean) => void }) {
  return (
    <label className={`flex items-center justify-between gap-4 py-3 ${disabled ? "opacity-60" : "cursor-pointer"}`}>
      <span className="min-w-0">
        <span className="block text-sm font-medium">{label}</span>
        {detail && <span className="block text-[13px] text-ink-soft">{detail}</span>}
      </span>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        aria-label={label}
        disabled={disabled}
        onClick={() => onChange(!checked)}
        className={`relative h-6 w-10 shrink-0 rounded-full transition-colors duration-150 disabled:cursor-not-allowed ${checked ? "bg-ink" : "bg-well ring-1 ring-rule ring-inset"}`}
      >
        <span
          aria-hidden
          className={`absolute top-0.5 left-0.5 size-5 rounded-full bg-counter shadow-lift transition-transform duration-150 ${checked ? "translate-x-4" : ""}`}
        />
      </button>
    </label>
  );
}

function Mutes({ businessId, muted, onChanged }: { businessId: string; muted: AlertKind[] | null; onChanged: () => void }) {
  const [busy, setBusy] = useState<AlertKind | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  if (!muted) return <LoaderCircle className="size-6 animate-spin text-ink-soft" aria-label="Cargando" />;
  const change = async (kind: AlertKind, receive: boolean) => {
    setBusy(kind);
    setProblem(null);
    try {
      await api.muteAlert(businessId, kind, !receive);
      onChanged();
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(null);
    }
  };
  return (
    <div>
      <div className="divide-y divide-rule-soft">
        {ALERT_KINDS.map((item) => (
          <Switch
            key={item.kind}
            label={item.label}
            detail={item.detail}
            checked={!muted.includes(item.kind)}
            disabled={busy !== null}
            onChange={(receive) => void change(item.kind, receive)}
          />
        ))}
      </div>
      <FormProblem message={problem} />
    </div>
  );
}

function Rules({ businessId, settings, onSaved }: { businessId: string; settings: AlertSettings; onSaved: (next: AlertSettings) => void }) {
  const [draft, setDraft] = useState(settings);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  const save = async (next: AlertSettings) => {
    setDraft(next);
    setSaving(true);
    setSaved(false);
    setProblem(null);
    try {
      await api.changeAlertSettings(businessId, {
        lowStock: next.lowStock,
        expiring: next.expiring,
        overdueCreditDays: next.overdueCreditDays,
        walletPending: next.walletPending,
        supplierDueDays: next.supplierDueDays,
        layawayOverdue: next.layawayOverdue,
        workOrderLate: next.workOrderLate,
        nrusCategory: next.nrusCategory ?? undefined,
        dailySummaryHour: next.dailySummaryHour ?? undefined,
      });
      setSaved(true);
      onSaved(next);
    } catch (reason) {
      setProblem(errorMessage(reason));
      setDraft(settings);
    } finally {
      setSaving(false);
    }
  };
  const toggle = (key: "lowStock" | "expiring" | "walletPending" | "layawayOverdue" | "workOrderLate") => (value: boolean) => void save({ ...draft, [key]: value });
  const days = (key: "overdueCreditDays" | "supplierDueDays", max: number) => (value: string) => {
    const number = Math.max(0, Math.min(max, Math.round(Number(value) || 0)));
    if (number !== draft[key]) void save({ ...draft, [key]: number });
  };

  return (
    <div>
      <p aria-live="polite" className="mb-1 flex h-5 items-center gap-1.5 text-sm text-ink-soft">
        {saving && (
          <>
            <LoaderCircle className="size-4 animate-spin" aria-hidden />
            Guardando…
          </>
        )}
        {saved && !saving && (
          <>
            <Check className="size-4 text-stamp" aria-hidden />
            Guardado para todos
          </>
        )}
      </p>
      <div className="divide-y divide-rule-soft">
        <Switch label="Poco stock" checked={draft.lowStock} disabled={saving} onChange={toggle("lowStock")} />
        <Switch label="Por vencer" detail={`Con ${draft.expiryAlertDays} días de anticipación; se cambia en Productos.`} checked={draft.expiring} disabled={saving} onChange={toggle("expiring")} />
        <Switch label="Pagos por confirmar" checked={draft.walletPending} disabled={saving} onChange={toggle("walletPending")} />
        <Days label="Fiado atrasado" detail="Avisa cuando un cliente debe desde hace estos días. 0 lo apaga." value={draft.overdueCreditDays} max={365} disabled={saving} onCommit={days("overdueCreditDays", 365)} />
        <Days label="Deudas con proveedores" detail="Avisa estos días antes de que venza una compra. 0 lo apaga." value={draft.supplierDueDays} max={90} disabled={saving} onCommit={days("supplierDueDays", 90)} />
        <Switch label="Separados vencidos" checked={draft.layawayOverdue} disabled={saving} onChange={toggle("layawayOverdue")} />
        <Switch label="Órdenes atrasadas" checked={draft.workOrderLate} disabled={saving} onChange={toggle("workOrderLate")} />
        <Choice
          label="Límite del Nuevo RUS"
          detail="Elige tu categoría para que avise antes de pasar el tope del mes."
          value={draft.nrusCategory ?? ""}
          disabled={saving}
          options={[
            { value: "", label: "No estoy en el Nuevo RUS" },
            { value: "ONE", label: "Categoría 1" },
            { value: "TWO", label: "Categoría 2" },
          ]}
          onChange={(value) => void save({ ...draft, nrusCategory: (value || null) as AlertSettings["nrusCategory"] })}
        />
        <Choice
          label="Resumen del día"
          detail="Cuánto se vendió, ganó y qué quedó pendiente, al cierre."
          value={draft.dailySummaryHour == null ? "" : String(draft.dailySummaryHour)}
          disabled={saving}
          options={[{ value: "", label: "No enviar" }, ...Array.from({ length: 24 }, (_, hour) => ({ value: String(hour), label: hourText(hour) }))]}
          onChange={(value) => void save({ ...draft, dailySummaryHour: (value === "" ? null : Number(value)) as AlertSettings["dailySummaryHour"] })}
        />
      </div>
      <FormProblem message={problem} />
    </div>
  );
}

function Days({ label, detail, value, max, disabled, onCommit }: { label: string; detail: string; value: number; max: number; disabled: boolean; onCommit: (value: string) => void }) {
  const [text, setText] = useState(String(value));
  return (
    <label className="flex items-center justify-between gap-4 py-3">
      <span className="min-w-0">
        <span className="block text-sm font-medium">{label}</span>
        <span className="block text-[13px] text-ink-soft">{detail}</span>
      </span>
      <span className="flex shrink-0 items-center gap-2">
        <input
          inputMode="numeric"
          value={text}
          disabled={disabled}
          maxLength={3}
          aria-label={`${label}: días`}
          onChange={(event) => setText(event.target.value.replace(/\D/g, ""))}
          onBlur={() => {
            const clean = String(Math.max(0, Math.min(max, Number(text) || 0)));
            setText(clean);
            onCommit(clean);
          }}
          onKeyDown={(event) => event.key === "Enter" && event.currentTarget.blur()}
          className="h-9 w-16 rounded-lg border border-rule bg-well px-2 text-right font-mono text-sm tabular outline-none focus:border-ink-soft"
        />
        <span className="text-sm text-ink-soft">días</span>
      </span>
    </label>
  );
}

function Choice({ label, detail, value, options, disabled, onChange }: { label: string; detail: string; value: string; options: { value: string; label: string }[]; disabled: boolean; onChange: (value: string) => void }) {
  return (
    <label className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 py-3">
      <span className="min-w-0">
        <span className="block text-sm font-medium">{label}</span>
        <span className="block text-[13px] text-ink-soft">{detail}</span>
      </span>
      <select
        value={value}
        disabled={disabled}
        onChange={(event) => onChange(event.target.value)}
        className="h-9 rounded-lg border border-rule bg-well px-2 text-sm outline-none focus:border-ink-soft"
      >
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
    </label>
  );
}

type PushState = "checking" | "unsupported" | "needs-install" | "denied" | "off" | "on";

/** What the device can tell at once; whether this device is already subscribed is asked afterwards. */
function initialPushState(): PushState {
  if (!("serviceWorker" in navigator) || !("PushManager" in window) || !("Notification" in window)) {
    // iPhone offers notifications only once the system is added to the home screen.
    const apple = /iPhone|iPad/.test(navigator.userAgent);
    return apple && !window.matchMedia("(display-mode: standalone)").matches ? "needs-install" : "unsupported";
  }
  return Notification.permission === "denied" ? "denied" : "checking";
}

/** Turns notifications on or off for this one device; each phone or computer is subscribed on its own. */
function PushSwitch() {
  const [state, setState] = useState<PushState>(initialPushState);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  useEffect(() => {
    if (state !== "checking") return;
    let active = true;
    navigator.serviceWorker
      .getRegistration("/sw.js")
      .then((registration) => registration?.pushManager.getSubscription())
      .then(
        (subscription) => active && setState(subscription ? "on" : "off"),
        () => active && setState("off"),
      );
    return () => {
      active = false;
    };
  }, [state]);

  const turnOn = async () => {
    setBusy(true);
    setProblem(null);
    try {
      const permission = await Notification.requestPermission();
      if (permission !== "granted") {
        setState(permission === "denied" ? "denied" : "off");
        return;
      }
      const registration = await navigator.serviceWorker.register("/sw.js");
      await navigator.serviceWorker.ready;
      const { publicKey } = await api.pushKey();
      const subscription = await registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: keyBytes(publicKey) });
      const json = subscription.toJSON();
      if (!json.endpoint || !json.keys?.p256dh || !json.keys.auth) throw new Error("Este navegador no dio los datos para avisarte.");
      await api.subscribePush({ endpoint: json.endpoint, keys: { p256dh: json.keys.p256dh, auth: json.keys.auth } });
      setState("on");
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  const turnOff = async () => {
    setBusy(true);
    setProblem(null);
    try {
      const registration = await navigator.serviceWorker.getRegistration("/sw.js");
      const subscription = await registration?.pushManager.getSubscription();
      if (subscription) {
        await api.unsubscribePush(subscription.endpoint);
        await subscription.unsubscribe();
      }
      setState("off");
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  if (state === "checking") return <LoaderCircle className="size-6 animate-spin text-ink-soft" aria-label="Cargando" />;
  if (state === "needs-install") {
    return <Note>En iPhone, primero toca Compartir y luego «Agregar a inicio». Abre el sistema desde ese ícono y vuelve aquí.</Note>;
  }
  if (state === "unsupported") return <Note>Este navegador no puede recibir avisos. Prueba con Chrome en tu celular.</Note>;
  if (state === "denied") {
    return <Note>Bloqueaste los avisos para este sitio. Actívalos en los permisos del navegador y vuelve a esta pantalla.</Note>;
  }
  return (
    <div className="space-y-3">
      {state === "on" ? (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-rule bg-shelf-raised px-4 py-3">
          <span className="flex items-center gap-2.5 text-sm font-medium">
            <BellRing className="size-4.5 text-stamp" aria-hidden />
            Activados en este celular
          </span>
          <button
            type="button"
            disabled={busy}
            onClick={() => void turnOff()}
            className="h-9 rounded-lg border border-rule px-3 text-sm font-medium transition-colors hover:border-rule-strong disabled:opacity-60"
          >
            Desactivar
          </button>
        </div>
      ) : (
        <button
          type="button"
          disabled={busy}
          onClick={() => void turnOn()}
          className="inline-flex h-11 items-center gap-2 rounded-xl bg-sign px-4 text-sm font-semibold text-on-sign shadow-lift transition-colors hover:bg-sign-pressed disabled:opacity-70"
        >
          {busy ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <BellRing className="size-4" aria-hidden />}
          Activar avisos en este celular
        </button>
      )}
      <FormProblem message={problem} />
    </div>
  );
}

function Note({ children }: { children: ReactNode }) {
  return (
    <p className="flex gap-2.5 rounded-xl border border-dashed border-rule px-4 py-3.5 text-sm text-ink-mid">
      <BellOff className="mt-0.5 size-4 shrink-0 text-ink-soft" aria-hidden />
      <span>{children}</span>
    </p>
  );
}
