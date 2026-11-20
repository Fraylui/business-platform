"use client";

import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { api, errorMessage } from "@/lib/api";
import { AuthShell } from "./auth-shell";
import { FormError, PasswordField, SubmitButton } from "./fields";

export function ChangePasswordForm() {
  const router = useRouter();
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await api.changePassword(current, next);
      router.replace("/inicio");
    } catch (failure) {
      setError(errorMessage(failure));
      setBusy(false);
    }
  };

  return (
    <AuthShell
      sign="Crea tu clave"
      lead="Cambia la clave temporal por una que solo tú conozcas."
      ticketLabel="CAMBIAR CONTRASEÑA"
      footer={<p className="py-3 text-sm text-ink-soft">Una frase fácil de recordar es más segura que letras al azar.</p>}
    >
      <form onSubmit={submit} className="space-y-4" noValidate>
        <PasswordField label="Clave temporal" value={current} onChange={setCurrent} autoComplete="current-password" />
        <PasswordField label="Nueva contraseña" value={next} onChange={setNext} autoComplete="new-password" hint="Mínimo 12 caracteres." />
        <FormError message={error} />
        <SubmitButton busy={busy} busyLabel="Guardando">
          Guardar
        </SubmitButton>
      </form>
    </AuthShell>
  );
}
