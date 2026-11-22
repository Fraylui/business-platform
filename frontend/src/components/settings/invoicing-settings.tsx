"use client";

import { Check, FileKey2, ShieldCheck, Zap } from "lucide-react";
import { useEffect, useState, type FormEvent, type ReactNode } from "react";
import { Chips, FormProblem, TextField } from "@/components/inventory/controls";
import { SaveStatus, SettingsBlock } from "@/components/ui/settings";
import { Loading } from "@/components/ui/page";
import { isValidRuc } from "@/domain/einvoice";
import { api, errorMessage, type InvoicingSetup, type Proof, type TaxProfileInput } from "@/lib/api";

type Regime = TaxProfileInput["regime"];

const REGIMES: { value: Regime; label: string; detail: string }[] = [
  { value: "NONE", label: "Sin RUC", detail: "Solo control interno" },
  { value: "NRUS", label: "Nuevo RUS", detail: "Boletas, nunca facturas" },
  { value: "RER", label: "RER", detail: "Boletas y facturas" },
  { value: "RMT", label: "MYPE Tributario", detail: "Boletas y facturas" },
  { value: "GENERAL", label: "General", detail: "Boletas y facturas" },
];

const dateFormat = new Intl.DateTimeFormat("es-PE", { dateStyle: "long", timeZone: "America/Lima" });

/**
 * The tax regime is internal control and every business sets it. The electronic invoicing guide appears only when
 * the business pays for the extra: whoever does not, never sees anything about SUNAT.
 */
export function InvoicingSettings({ businessId }: { businessId: string }) {
  const [setup, setSetup] = useState<InvoicingSetup | null>(null);
  const [problem, setProblem] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    api.invoicingSetup(businessId).then(
      (loaded) => active && setSetup(loaded),
      (reason: unknown) => active && setProblem(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  return (
    <>
      <SettingsBlock title="Régimen tributario" note="Con qué régimen está tu negocio en SUNAT. Sirve para avisarte a tiempo si te acercas al tope de tu régimen.">
        {setup ? <ProfileForm businessId={businessId} setup={setup} onSaved={setSetup} /> : problem ? <FormProblem message={problem} /> : <Loading shape="block" />}
      </SettingsBlock>
      {setup?.extraEnabled && (
        <SettingsBlock title="Facturación electrónica" note="Boletas y facturas que llegan solas a SUNAT, firmadas con tu certificado. Cinco pasos, una sola vez.">
          <Guide businessId={businessId} setup={setup} onChange={setSetup} />
        </SettingsBlock>
      )}
    </>
  );
}

function ProfileForm({ businessId, setup, onSaved }: { businessId: string; setup: InvoicingSetup; onSaved: (setup: InvoicingSetup) => void }) {
  const initial = setup.profile;
  const [form, setForm] = useState<TaxProfileInput>({
    regime: initial.regime,
    ruc: initial.ruc ?? "",
    legalName: initial.legalName ?? "",
    tradeName: initial.tradeName ?? "",
    address: initial.address ?? "",
    ubigeo: initial.ubigeo ?? "",
    defaultDocument: initial.defaultDocument,
    igvPlan: initial.igvPlan,
    creditDays: initial.creditDays,
  });
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const set = (patch: Partial<TaxProfileInput>) => {
    setForm((current) => ({ ...current, ...patch }));
    setSaved(false);
  };
  const hasRuc = form.regime !== "NONE";
  const rucError = hasRuc && form.ruc && form.ruc.length === 11 && !isValidRuc(form.ruc) ? "Ese RUC no es válido. Revisa los 11 números." : undefined;

  const save = async (event: FormEvent) => {
    event.preventDefault();
    setSaving(true);
    setProblem(null);
    try {
      const clean = hasRuc ? form : { ...form, ruc: "", legalName: "", tradeName: "", address: "", ubigeo: "" };
      onSaved(await api.saveTaxProfile(businessId, clean));
      setSaved(true);
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={save} className="space-y-5">
      <fieldset>
        <legend className="sr-only">Régimen</legend>
        <div role="radiogroup" aria-label="Régimen" className="grid grid-cols-2 gap-2 sm:grid-cols-3">
          {REGIMES.map((option) => {
            const selected = form.regime === option.value;
            return (
              <button
                key={option.value}
                type="button"
                role="radio"
                aria-checked={selected}
                onClick={() => set({ regime: option.value })}
                className={`min-h-16 rounded-xl border px-3 py-2.5 text-left transition-colors ${selected ? "border-ink bg-shelf-raised" : "border-rule hover:border-rule-strong"}`}
              >
                <span className="block font-semibold">{option.label}</span>
                <span className="block text-[13px] text-ink-soft">{option.detail}</span>
              </button>
            );
          })}
        </div>
      </fieldset>

      {hasRuc && (
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField label="RUC" value={form.ruc ?? ""} onChange={(event) => set({ ruc: event.target.value.replace(/\D/g, "").slice(0, 11) })} inputMode="numeric" autoComplete="off" error={rucError} />
          <TextField label="Razón social" hint="Tal como figura en SUNAT." value={form.legalName ?? ""} onChange={(event) => set({ legalName: event.target.value })} maxLength={200} />
          <TextField label="Nombre comercial" hint="Opcional. El que ven tus clientes." value={form.tradeName ?? ""} onChange={(event) => set({ tradeName: event.target.value })} maxLength={200} />
          <TextField label="Dirección fiscal" value={form.address ?? ""} onChange={(event) => set({ address: event.target.value })} maxLength={200} />
          <TextField
            label="Ubigeo"
            hint="Los 6 números de tu distrito. Huamanga, Ayacucho: 050101."
            value={form.ubigeo ?? ""}
            onChange={(event) => set({ ubigeo: event.target.value.replace(/\D/g, "").slice(0, 6) })}
            inputMode="numeric"
          />
          <Chips
            legend="IGV que cobras"
            value={form.igvPlan ?? "GENERAL"}
            onChange={(igvPlan) => set({ igvPlan })}
            options={[
              { value: "GENERAL", label: "General · 18 %" },
              { value: "MYPE_REDUCED", label: "Restaurante u hotel MYPE" },
            ]}
          />
        </div>
      )}
      {hasRuc && form.igvPlan === "MYPE_REDUCED" && (
        <p className="text-sm text-ink-soft">La tasa reducida cambia sola cada año: 10.5 % en 2026 y 15 % en 2027. Confírmala con tu contador.</p>
      )}

      {setup.extraEnabled && hasRuc && (
        <Chips
          legend="Al cobrar, emitir por defecto"
          value={form.defaultDocument as "TICKET" | "RECEIPT" | "ASK"}
          onChange={(defaultDocument) => set({ defaultDocument })}
          options={[
            { value: "TICKET", label: "Ticket interno" },
            { value: "RECEIPT", label: "Boleta" },
            { value: "ASK", label: "Preguntar cada vez" },
          ]}
        />
      )}

      {setup.extraEnabled && hasRuc && form.regime !== "NRUS" && (
        <div className="max-w-xs">
          <TextField
            label="Plazo para facturas al crédito (días)"
            hint="Cuando fías con factura, la cuota vence en estos días."
            inputMode="numeric"
            value={String(form.creditDays ?? 15)}
            onChange={(event) => set({ creditDays: Number(event.target.value.replace(/\D/g, "").slice(0, 3)) || undefined })}
          />
        </div>
      )}

      <FormProblem message={problem} />
      <div className="flex items-center gap-4">
        <button type="submit" disabled={saving || Boolean(rucError)} className="inline-flex h-11 items-center rounded-xl bg-ink px-4 font-semibold text-counter disabled:opacity-50">
          Guardar
        </button>
        <SaveStatus saving={saving} saved={saved} />
      </div>
    </form>
  );
}

type StepKey = "PROFILE" | "CERTIFICATE" | "SOL" | "TEST" | "PRODUCTION";

const STEP_TITLES: Record<StepKey, string> = {
  PROFILE: "Datos del negocio",
  CERTIFICATE: "Tu firma digital",
  SOL: "Tu acceso a SUNAT",
  TEST: "Prueba con SUNAT",
  PRODUCTION: "Emitir de verdad",
};

/** A start list: what is done reads as one line, and only the next step is open. */
function Guide({ businessId, setup, onChange }: { businessId: string; setup: InvoicingSetup; onChange: (setup: InvoicingSetup) => void }) {
  const steps = setup.steps as { key: StepKey; done: boolean }[];
  const next = steps.find((step) => !step.done)?.key ?? null;
  // The open step follows the next pending one, until the person opens another by hand.
  const [chosen, setChosen] = useState<{ when: StepKey | null; open: StepKey | null }>({ when: next, open: next });
  const open = chosen.when === next ? chosen.open : next;
  const setOpen = (key: StepKey | null) => setChosen({ when: next, open: key });
  const reload = async () => onChange(await api.invoicingSetup(businessId));
  const doneCount = steps.filter((step) => step.done).length;

  return (
    <div>
      <div className="flex gap-1" aria-label={`${doneCount} de ${steps.length} pasos listos`} role="img">
        {steps.map((step) => (
          <span key={step.key} className={`h-1.5 flex-1 rounded-full ${step.done ? "bg-stamp" : "bg-well ring-1 ring-rule ring-inset"}`} />
        ))}
      </div>
      {setup.ready && (
        <p className="mt-4 flex items-center gap-2 rounded-xl bg-stamp-wash px-3 py-2.5 font-semibold text-stamp">
          <ShieldCheck className="size-5" aria-hidden />
          Emitiendo boletas y facturas. Cada comprobante llega solo a SUNAT.
        </p>
      )}
      <ol className="mt-4 divide-y divide-rule-soft rounded-xl border border-rule">
        {steps.map((step, index) => (
          <li key={step.key} className="p-3">
            <button
              type="button"
              aria-expanded={open === step.key}
              onClick={() => setOpen(open === step.key ? null : step.key)}
              className="flex w-full items-center gap-3 text-left"
            >
              <span className={`grid size-7 shrink-0 place-items-center rounded-full text-sm font-semibold ${step.done ? "bg-stamp text-white" : "border border-rule-strong text-ink-mid"}`}>
                {step.done ? <Check className="size-4" aria-hidden /> : index + 1}
              </span>
              <span className="min-w-0 flex-1 font-semibold">{STEP_TITLES[step.key]}</span>
              <span className="text-sm text-ink-soft">{step.done ? "Listo" : step.key === next ? "Sigue" : ""}</span>
            </button>
            {open === step.key && (
              <div className="mt-3 pl-10">
                <StepBody step={step.key} businessId={businessId} setup={setup} onDone={reload} />
              </div>
            )}
          </li>
        ))}
      </ol>
      {setup.series.length > 0 && (
        <p className="mt-3 text-sm text-ink-soft">
          Series: {setup.series.map((item) => `${item.series} (${item.branchName})`).join(" · ")}
        </p>
      )}
    </div>
  );
}

function StepBody({ step, businessId, setup, onDone }: { step: StepKey; businessId: string; setup: InvoicingSetup; onDone: () => Promise<void> }) {
  switch (step) {
    case "PROFILE":
      return <p className="text-sm text-ink-soft">Completa arriba el régimen, el RUC, la razón social, la dirección y el ubigeo, y guarda.</p>;
    case "CERTIFICATE":
      return <CertificateStep businessId={businessId} setup={setup} onDone={onDone} />;
    case "SOL":
      return <SolStep businessId={businessId} setup={setup} onDone={onDone} />;
    case "TEST":
      return <TestStep businessId={businessId} onDone={onDone} />;
    case "PRODUCTION":
      return <GoLiveStep businessId={businessId} setup={setup} onDone={onDone} />;
  }
}

/** Asked before any secret changes: the person's own password, and a code if they use two steps. */
function ProofFields({ proof, onChange }: { proof: Proof; onChange: (proof: Proof) => void }) {
  return (
    <div className="grid gap-3 rounded-lg bg-well p-3 sm:grid-cols-2">
      <TextField label="Tu contraseña" hint="Para confirmar que eres tú." type="password" autoComplete="current-password" value={proof.password} onChange={(event) => onChange({ ...proof, password: event.target.value })} />
      <TextField
        label="Código de verificación"
        hint="Solo si usas verificación en dos pasos."
        inputMode="numeric"
        autoComplete="one-time-code"
        value={proof.code ?? ""}
        onChange={(event) => onChange({ ...proof, code: event.target.value.trim() })}
      />
    </div>
  );
}

function useAction(onDone: () => Promise<void>) {
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const run = async (work: () => Promise<unknown>) => {
    setBusy(true);
    setProblem(null);
    try {
      await work();
      await onDone();
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };
  return { busy, problem, run };
}

function StepButton({ busy, disabled, icon, children }: { busy: boolean; disabled?: boolean; icon?: ReactNode; children: ReactNode }) {
  return (
    <button type="submit" disabled={busy || disabled} className="inline-flex h-11 items-center gap-2 rounded-xl bg-ink px-4 font-semibold text-counter disabled:opacity-50">
      {icon}
      {busy ? "Un momento…" : children}
    </button>
  );
}

function CertificateStep({ businessId, setup, onDone }: { businessId: string; setup: InvoicingSetup; onDone: () => Promise<void> }) {
  const [file, setFile] = useState<File | null>(null);
  const [password, setPassword] = useState("");
  const [proof, setProof] = useState<Proof>({ password: "" });
  const { busy, problem, run } = useAction(onDone);
  const current = setup.credential;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!file) return;
    void run(async () => {
      const bytes = new Uint8Array(await file.arrayBuffer());
      let binary = "";
      bytes.forEach((byte) => (binary += String.fromCharCode(byte)));
      await api.uploadCertificate(businessId, btoa(binary), password, proof);
      setPassword("");
      setProof({ password: "" });
    });
  };

  return (
    <form onSubmit={submit} className="space-y-3">
      {current.certificateValidUntil && (
        <p className={`text-sm ${current.certificateExpired ? "font-semibold text-danger" : "text-ink-soft"}`}>
          {current.certificateExpired ? "Tu certificado venció el " : "Tu certificado vale hasta el "}
          {dateFormat.format(new Date(`${current.certificateValidUntil}T12:00:00`))}.
        </p>
      )}
      <p className="text-sm text-ink-soft">
        ¿No lo tienes? SUNAT lo da gratis: en SUNAT en línea (SOL), entra a Empresa → Comprobantes de pago → Certificado Digital Tributario y descarga el archivo .pfx.
      </p>
      <label className="flex min-h-12 cursor-pointer items-center gap-3 rounded-lg border border-dashed border-rule-strong px-3 py-2 text-sm">
        <FileKey2 className="size-5 shrink-0 text-ink-soft" aria-hidden />
        <span className="min-w-0 flex-1 truncate">{file ? file.name : "Elegir el archivo .pfx o .p12"}</span>
        <input type="file" accept=".pfx,.p12,application/x-pkcs12" className="sr-only" onChange={(event) => setFile(event.target.files?.[0] ?? null)} />
      </label>
      <TextField label="Contraseña del certificado" type="password" autoComplete="off" value={password} onChange={(event) => setPassword(event.target.value)} />
      <ProofFields proof={proof} onChange={setProof} />
      <FormProblem message={problem} />
      <StepButton busy={busy} disabled={!file || !proof.password}>
        Guardar firma
      </StepButton>
    </form>
  );
}

function SolStep({ businessId, setup, onDone }: { businessId: string; setup: InvoicingSetup; onDone: () => Promise<void> }) {
  const [user, setUser] = useState(setup.credential.solUser ?? "");
  const [password, setPassword] = useState("");
  const [proof, setProof] = useState<Proof>({ password: "" });
  const { busy, problem, run } = useAction(onDone);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    void run(async () => {
      await api.saveSol(businessId, user, password, proof);
      setPassword("");
      setProof({ password: "" });
    });
  };

  return (
    <form onSubmit={submit} className="space-y-3">
      <p className="text-sm text-ink-soft">
        Usa un usuario secundario, nunca tu clave principal. En SUNAT en línea, crea un usuario secundario solo para facturar y dale el permiso de emisión de comprobantes electrónicos.
      </p>
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Usuario secundario" value={user} onChange={(event) => setUser(event.target.value.toUpperCase())} autoComplete="off" maxLength={20} />
        <TextField label="Clave del usuario secundario" type="password" autoComplete="off" value={password} onChange={(event) => setPassword(event.target.value)} />
      </div>
      <ProofFields proof={proof} onChange={setProof} />
      <FormProblem message={problem} />
      <StepButton busy={busy} disabled={!user || !password || !proof.password}>
        Guardar acceso
      </StepButton>
    </form>
  );
}

function TestStep({ businessId, onDone }: { businessId: string; onDone: () => Promise<void> }) {
  const [result, setResult] = useState<{ passed: boolean; message: string } | null>(null);
  const { busy, problem, run } = useAction(onDone);
  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        void run(async () => setResult(await api.testSunat(businessId)));
      }}
      className="space-y-3"
    >
      <p className="text-sm text-ink-soft">Mandamos una factura de muestra al ambiente de pruebas de SUNAT con tu firma. No usa tus números reales ni tiene valor.</p>
      {result && (
        <p role="status" className={`rounded-lg px-3 py-2.5 text-sm font-semibold ${result.passed ? "bg-stamp-wash text-stamp" : "bg-danger/10 text-danger"}`}>
          {result.message}
        </p>
      )}
      <FormProblem message={problem} />
      <StepButton busy={busy} icon={<Zap className="size-4" aria-hidden />}>
        Probar con SUNAT
      </StepButton>
    </form>
  );
}

function GoLiveStep({ businessId, setup, onDone }: { businessId: string; setup: InvoicingSetup; onDone: () => Promise<void> }) {
  const [sure, setSure] = useState(false);
  const { busy, problem, run } = useAction(onDone);
  const before = setup.steps.filter((step) => step.key !== "PRODUCTION").every((step) => step.done);
  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        void run(() => api.goLive(businessId));
      }}
      className="space-y-3"
    >
      {setup.credential.testedRecently && (
        <p role="status" className="flex items-center gap-2 rounded-lg bg-stamp-wash px-3 py-2.5 text-sm font-semibold text-stamp">
          <Check className="size-4" aria-hidden />
          SUNAT aceptó tu prueba. Tu firma y tus datos están bien.
        </p>
      )}
      <p className="text-sm text-ink-soft">Desde aquí, cada boleta y factura que emitas va a SUNAT y tiene valor legal. No se puede volver al modo de prueba.</p>
      <label className="flex items-center gap-3 text-sm font-semibold">
        <input type="checkbox" checked={sure} onChange={(event) => setSure(event.target.checked)} className="size-5 accent-[var(--ink)]" />
        Entiendo, quiero emitir de verdad
      </label>
      <FormProblem message={problem} />
      <StepButton busy={busy} disabled={!before || !sure} icon={<ShieldCheck className="size-4" aria-hidden />}>
        Activar emisión real
      </StepButton>
    </form>
  );
}
