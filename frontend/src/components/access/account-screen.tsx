"use client";

import { LogOut } from "lucide-react";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { api, ApiError, errorMessage, type Me } from "@/lib/api";
import { Field, FormError, PasswordField, SubmitButton } from "./fields";
import { AccessBar } from "./session-gate";
import { TwoStepPanel } from "./two-step-panel";

export function AccountScreen({ me }: { me: Me }) {
  const { person, confirmedEmail } = me;
  const router = useRouter();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [emailError, setEmailError] = useState<string>();
  const [passwordError, setPasswordError] = useState<string>();
  const [error, setError] = useState<string | null>(null);
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setEmailError(undefined);
    setPasswordError(undefined);
    setError(null);
    const address = email.trim();
    if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(address)) {
      setEmailError("Revisa tu correo.");
      return;
    }
    setBusy(true);
    try {
      await api.changeEmail(address, password);
      setSentTo(address);
      setEmail("");
      setPassword("");
    } catch (failure) {
      if (failure instanceof ApiError && failure.code === "INVALID_CREDENTIALS") setPasswordError(failure.message);
      else setError(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="min-h-dvh">
      <AccessBar />
      <main className="mx-auto w-full max-w-xl px-4 py-6 sm:px-6">
        <h1 className="font-display text-6xl leading-none font-black uppercase">Mi cuenta</h1>

        <dl className="mt-5 divide-y divide-rule border-y border-rule">
          <div className="py-3">
            <dt className="text-sm text-ink-soft">Nombre</dt>
            <dd className="font-semibold">
              {person.firstNames} {person.paternalSurname} {person.maternalSurname}
            </dd>
          </div>
          <div className="py-3">
            <dt className="text-sm text-ink-soft">Celular</dt>
            <dd className="font-mono font-medium">{person.phone}</dd>
          </div>
          <div className="py-3">
            <dt className="text-sm text-ink-soft">Correo para recuperar tu cuenta</dt>
            <dd className={confirmedEmail ? "font-semibold break-all" : "font-semibold text-warn"}>{confirmedEmail ?? "Sin confirmar"}</dd>
          </div>
        </dl>

        <div className="paper-shadow mt-6">
          <div className="torn-paper px-5 pt-7 pb-8">
            <p className="font-mono text-xs text-paper-ink-soft">{confirmedEmail ? "CAMBIAR CORREO" : "AGREGAR CORREO"}</p>
            <div className="dashed-rule mt-3 mb-4" />
            {sentTo && (
              <p role="status" className="mb-4 rounded-lg bg-stamp-wash px-3 py-2.5 text-sm font-semibold text-paper-stamp">
                Enviamos un enlace a {sentTo}. Ábrelo para confirmar.
              </p>
            )}
            <form onSubmit={submit} className="space-y-4" noValidate>
              <Field
                label="Correo"
                type="email"
                inputMode="email"
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                autoComplete="email"
                maxLength={254}
                error={emailError}
              />
              <PasswordField label="Tu contraseña actual" value={password} onChange={setPassword} autoComplete="current-password" error={passwordError} />
              <FormError message={error} />
              <SubmitButton busy={busy} busyLabel="Enviando">
                Enviar enlace
              </SubmitButton>
            </form>
          </div>
        </div>

        <TwoStepPanel initiallyEnabled={me.twoStepEnabled} />

        <button
          type="button"
          onClick={async () => {
            await api.logout().catch(() => undefined);
            router.replace("/ingresar");
          }}
          className="mt-8 inline-flex h-12 w-full items-center justify-center gap-2 rounded-xl border border-rule-strong font-semibold sm:hidden"
        >
          <LogOut className="size-5" aria-hidden />
          Salir
        </button>
      </main>
    </div>
  );
}
