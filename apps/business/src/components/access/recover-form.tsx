"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { api, errorMessage } from "@/lib/api";
import { AuthShell } from "./auth-shell";
import { FormError, PhoneField, SubmitButton } from "./fields";

export function RecoverForm() {
  const [phone, setPhone] = useState("");
  const [phoneError, setPhoneError] = useState<string>();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState(false);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!/^9\d{8}$/.test(phone)) {
      setPhoneError("Escribe tu celular de 9 dígitos.");
      return;
    }
    setPhoneError(undefined);
    setBusy(true);
    setError(null);
    try {
      await api.requestPasswordReset(phone);
      setSent(true);
    } catch (failure) {
      setError(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  };

  return (
    <AuthShell
      sign="Recupera tu acceso"
      lead="Te enviamos un enlace al correo que confirmaste en tu cuenta."
      ticketLabel="RECUPERAR CONTRASEÑA"
      footer={
        <Link href="/ingresar" className="inline-block py-3 font-bold text-ink underline underline-offset-4">
          Volver a ingresar
        </Link>
      }
    >
      {sent ? (
        <div role="status" className="space-y-3">
          <p className="font-display text-3xl leading-none font-black uppercase">Revisa tu correo</p>
          <p>Si la cuenta tiene un correo confirmado, te enviamos un enlace. Vence en 30 minutos.</p>
          <p className="text-sm text-paper-ink-soft">
            ¿No tienes correo? Si eres trabajador, pide una clave temporal al dueño. Si eres dueño, comunícate con soporte.
          </p>
        </div>
      ) : (
        <form onSubmit={submit} className="space-y-4" noValidate>
          <PhoneField value={phone} onChange={setPhone} error={phoneError} />
          <FormError message={error} />
          <SubmitButton busy={busy} busyLabel="Enviando">
            Enviar enlace
          </SubmitButton>
        </form>
      )}
    </AuthShell>
  );
}
