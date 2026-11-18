"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useState, type FormEvent } from "react";
import { api, ApiError, errorMessage } from "@/lib/api";
import { AuthShell } from "./auth-shell";
import { FormError, PasswordField, SubmitButton } from "./fields";

export function ResetPasswordForm() {
  const token = useSearchParams().get("token") ?? "";
  const [password, setPassword] = useState("");
  const [repeated, setRepeated] = useState("");
  const [fieldError, setFieldError] = useState<string>();
  const [repeatError, setRepeatError] = useState<string>();
  const [error, setError] = useState<string | null>(token ? null : "Este enlace ya no sirve. Pide uno nuevo.");
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setFieldError(undefined);
    setRepeatError(undefined);
    if ([...password].length < 12) {
      setFieldError("Usa al menos 12 caracteres.");
      return;
    }
    if (password !== repeated) {
      setRepeatError("Las contraseñas no coinciden.");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api.confirmPasswordReset(token, password);
      setDone(true);
    } catch (failure) {
      if (failure instanceof ApiError && failure.code === "WEAK_PASSWORD") setFieldError(failure.message);
      else setError(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  };

  return (
    <AuthShell
      sign="Nueva contraseña"
      lead="Elige una frase fácil de recordar y difícil de adivinar."
      ticketLabel="CREAR CONTRASEÑA"
      footer={
        <Link href={done ? "/ingresar" : "/recuperar"} className="inline-block py-3 font-bold text-ink underline underline-offset-4">
          {done ? "Ir a ingresar" : "Pedir otro enlace"}
        </Link>
      }
    >
      {done ? (
        <div role="status" className="space-y-2">
          <p className="font-display text-3xl leading-none font-black uppercase">Contraseña cambiada</p>
          <p>Cerramos tus sesiones abiertas. Ingresa con tu nueva contraseña.</p>
        </div>
      ) : (
        <form onSubmit={submit} className="space-y-4" noValidate>
          <PasswordField label="Nueva contraseña" value={password} onChange={setPassword} autoComplete="new-password" hint="Mínimo 12 caracteres." error={fieldError} />
          <PasswordField label="Repite la contraseña" value={repeated} onChange={setRepeated} autoComplete="new-password" error={repeatError} />
          <FormError message={error} />
          <SubmitButton busy={busy} busyLabel="Guardando">
            Guardar
          </SubmitButton>
        </form>
      )}
    </AuthShell>
  );
}
