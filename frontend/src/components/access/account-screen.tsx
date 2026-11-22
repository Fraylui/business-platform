"use client";

import { Page, PageHeader } from "@/components/ui/page";
import Link from "next/link";
import { useEffect, useState, type FormEvent } from "react";
import { api, ApiError, errorMessage, type Me } from "@/lib/api";
import { SettingsBlock } from "@/components/ui/settings";
import { Field, FormError, PasswordField, SubmitButton } from "./fields";
import { AccessBar } from "./session-gate";
import { TwoStepPanel } from "./two-step-panel";

export function AccountScreen({ me }: { me: Me }) {
  const { person, confirmedEmail } = me;
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [emailError, setEmailError] = useState<string>();
  const [passwordError, setPasswordError] = useState<string>();
  const [error, setError] = useState<string | null>(null);
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  // Only people who run the platform get an answer; for everyone else the panel does not exist.
  const [operator, setOperator] = useState(false);

  useEffect(() => {
    let active = true;
    api.panelCheck().then(
      (check) => active && setOperator(check.operator),
      () => undefined,
    );
    return () => {
      active = false;
    };
  }, []);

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
      <Page measure="reading">
        <PageHeader area="Cuenta" title="Mi cuenta" lead="Tus datos y cómo proteges tu acceso.">
          {operator && (
            <Link href="/panel" className="inline-flex h-9 items-center rounded-lg border border-rule bg-shelf-raised px-3 text-sm font-medium hover:border-rule-strong">
              Panel interno
            </Link>
          )}
        </PageHeader>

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

        <SettingsBlock
          title={confirmedEmail ? "Cambiar correo" : "Agregar correo"}
          note="Sirve para recuperar tu cuenta si olvidas tu contraseña. Te enviamos un enlace para confirmarlo."
        >
          {sentTo && (
            <p role="status" className="mb-4 rounded-lg bg-stamp-wash px-3 py-2.5 text-sm font-semibold text-stamp">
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
            <SubmitButton fit busy={busy} busyLabel="Enviando">
              Enviar enlace
            </SubmitButton>
          </form>
        </SettingsBlock>

        <TwoStepPanel initiallyEnabled={me.twoStepEnabled} />
      </Page>
    </div>
  );
}
