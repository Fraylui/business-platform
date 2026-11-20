"use client";

import { useMemo, useState, type FormEvent } from "react";
import { encode } from "uqr";
import { api, ApiError, errorMessage, type TwoStepEnrollment } from "@/lib/api";
import { SettingsBlock } from "@/components/ui/settings";
import { Field, FormError, PasswordField, SubmitButton } from "./fields";

type Stage = "idle" | "password" | "scan" | "codes" | "disable";

const quietButton = "flex h-11 w-fit items-center font-semibold text-ink-soft underline underline-offset-4 hover:text-ink";
const mainButton = "h-11 w-fit rounded-xl bg-ink px-5 font-semibold text-counter transition-opacity hover:opacity-90";

/** Scanners need dark squares on white, so these colors do not follow the theme. */
function SetupQr({ value }: { value: string }) {
  const { path, size } = useMemo(() => {
    const { data, size: modules } = encode(value, { border: 2 });
    const squares = data.flatMap((row, y) => row.flatMap((dark, x) => (dark ? [`M${x} ${y}h1v1h-1z`] : [])));
    return { path: squares.join(""), size: modules };
  }, [value]);
  return (
    <svg viewBox={`0 0 ${size} ${size}`} role="img" aria-label="Código para agregar tu cuenta" className="mx-auto hidden size-48 rounded-lg bg-white sm:block">
      <path d={path} fill="#000" />
    </svg>
  );
}

export function TwoStepPanel({ initiallyEnabled }: { initiallyEnabled: boolean }) {
  const [enabled, setEnabled] = useState(initiallyEnabled);
  const [stage, setStage] = useState<Stage>("idle");
  const [password, setPassword] = useState("");
  const [code, setCode] = useState("");
  const [enrollment, setEnrollment] = useState<TwoStepEnrollment | null>(null);
  const [recoveryCodes, setRecoveryCodes] = useState<string[]>([]);
  const [copied, setCopied] = useState(false);
  const [passwordError, setPasswordError] = useState<string>();
  const [codeError, setCodeError] = useState<string>();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const go = (next: Stage) => {
    setStage(next);
    setPassword("");
    setCode("");
    setPasswordError(undefined);
    setCodeError(undefined);
    setError(null);
  };

  const attempt = async (work: () => Promise<void>) => {
    setBusy(true);
    setPasswordError(undefined);
    setCodeError(undefined);
    setError(null);
    try {
      await work();
    } catch (failure) {
      if (failure instanceof ApiError && failure.code === "INVALID_CREDENTIALS") setPasswordError(failure.message);
      else if (failure instanceof ApiError && failure.code === "INVALID_TWO_STEP_CODE") setCodeError(failure.message);
      else setError(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  };

  const begin = (event: FormEvent) => {
    event.preventDefault();
    void attempt(async () => {
      setEnrollment(await api.beginTwoStep(password));
      go("scan");
    });
  };

  const confirm = (event: FormEvent) => {
    event.preventDefault();
    void attempt(async () => {
      const result = await api.confirmTwoStep(code);
      setRecoveryCodes(result.recoveryCodes);
      setEnabled(true);
      setEnrollment(null);
      go("codes");
    });
  };

  const disable = (event: FormEvent) => {
    event.preventDefault();
    void attempt(async () => {
      await api.disableTwoStep(password, code.trim());
      setEnabled(false);
      go("idle");
    });
  };

  const copyCodes = async () => {
    try {
      await navigator.clipboard.writeText(recoveryCodes.join("\n"));
      setCopied(true);
    } catch {
      setCopied(false);
    }
  };

  return (
    <SettingsBlock title="Verificación en dos pasos" note="Aunque alguien descubra tu contraseña, no podrá entrar sin el código de tu teléfono.">

        {stage === "idle" && (
          <div className="space-y-4">
            <p className={enabled ? "font-semibold text-stamp" : "font-semibold text-ink"}>{enabled ? "Activada" : "Sin activar"}</p>
            <p className="text-ink-soft">
              {enabled
                ? "Al ingresar te pediremos tu contraseña y un código de tu aplicación."
                : "Necesitas una aplicación de autenticación en tu celular, como Google Authenticator. Toma un minuto."}
            </p>
            {enabled ? (
              <button type="button" onClick={() => go("disable")} className={quietButton}>
                Desactivar verificación
              </button>
            ) : (
              <button type="button" onClick={() => go("password")} className={mainButton}>
                Activar verificación
              </button>
            )}
          </div>
        )}

        {stage === "password" && (
          <form onSubmit={begin} className="space-y-4" noValidate>
            <PasswordField label="Confirma tu contraseña" value={password} onChange={setPassword} autoComplete="current-password" error={passwordError} />
            <FormError message={error} />
            <SubmitButton fit busy={busy} busyLabel="Preparando">
              Continuar
            </SubmitButton>
            <button type="button" onClick={() => go("idle")} className={quietButton}>
              Cancelar
            </button>
          </form>
        )}

        {stage === "scan" && enrollment && (
          <form onSubmit={confirm} className="space-y-4" noValidate>
            <p className="text-ink-soft">Usa una aplicación de autenticación, como Google Authenticator o Microsoft Authenticator.</p>
            <SetupQr value={enrollment.setupUri} />
            <a href={enrollment.setupUri} className="flex h-13 items-center justify-center rounded-xl border border-rule-strong font-semibold text-ink sm:hidden">
              Abrir en mi aplicación
            </a>
            <div>
              <p className="text-sm font-semibold text-ink">O escribe esta clave</p>
              <code aria-label="Clave para tu aplicación" className="mt-1 block rounded-lg bg-well px-3 py-2.5 font-mono text-sm break-all text-ink">
                {enrollment.secret}
              </code>
            </div>
            <Field
              label="Código de 6 dígitos"
              value={code}
              onChange={(event) => setCode(event.target.value.replace(/\D/g, "").slice(0, 6))}
              inputMode="numeric"
              autoComplete="one-time-code"
              maxLength={6}
              error={codeError}
            />
            <FormError message={error} />
            <SubmitButton fit busy={busy} busyLabel="Verificando">
              Activar
            </SubmitButton>
            <button type="button" onClick={() => go("idle")} className={quietButton}>
              Cancelar
            </button>
          </form>
        )}

        {stage === "codes" && (
          <div className="space-y-4">
            <p className="font-semibold text-ink">Guarda estos códigos ahora</p>
            <p className="text-ink-soft">Te servirán si pierdes tu teléfono. Cada uno funciona una sola vez y no volverán a mostrarse.</p>
            <ul aria-label="Códigos de recuperación" className="space-y-1 rounded-lg bg-well px-3 py-3 font-mono text-xs break-all text-ink">
              {recoveryCodes.map((recoveryCode) => (
                <li key={recoveryCode}>{recoveryCode}</li>
              ))}
            </ul>
            <button type="button" onClick={() => void copyCodes()} className="flex h-11 w-fit items-center justify-center rounded-xl px-5 border border-rule-strong font-semibold text-ink">
              {copied ? "Copiados" : "Copiar códigos"}
            </button>
            <button
              type="button"
              onClick={() => {
                setRecoveryCodes([]);
                setCopied(false);
                go("idle");
              }}
              className={mainButton}
            >
              Ya los guardé
            </button>
          </div>
        )}

        {stage === "disable" && (
          <form onSubmit={disable} className="space-y-4" noValidate>
            <PasswordField label="Confirma tu contraseña" value={password} onChange={setPassword} autoComplete="current-password" error={passwordError} />
            <Field
              label="Código de tu aplicación o de recuperación"
              value={code}
              onChange={(event) => setCode(event.target.value)}
              autoComplete="one-time-code"
              maxLength={40}
              error={codeError}
            />
            <FormError message={error} />
            <SubmitButton fit busy={busy} busyLabel="Desactivando">
              Desactivar
            </SubmitButton>
            <button type="button" onClick={() => go("idle")} className={quietButton}>
              Cancelar
            </button>
          </form>
        )}
    </SettingsBlock>
  );
}
