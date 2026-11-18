"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useState } from "react";
import { api, errorMessage } from "@/lib/api";
import { AuthShell } from "./auth-shell";
import { FormError, SubmitButton } from "./fields";

/** Waits for a tap, because mail scanners open links without the person being there. */
export function ConfirmEmail() {
  const token = useSearchParams().get("token") ?? "";
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const [error, setError] = useState<string | null>(token ? null : "Este enlace ya no sirve. Pide uno nuevo.");

  const confirm = async () => {
    setBusy(true);
    setError(null);
    try {
      await api.confirmEmail(token);
      setDone(true);
    } catch (failure) {
      setError(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  };

  return (
    <AuthShell
      sign="Confirma tu correo"
      lead="Así podrás recuperar tu contraseña si algún día la olvidas."
      ticketLabel="CONFIRMAR CORREO"
      footer={
        <Link href="/" className="inline-block py-3 font-bold text-ink underline underline-offset-4">
          Ir a mi negocio
        </Link>
      }
    >
      {done ? (
        <p role="status" className="font-display text-3xl leading-none font-black uppercase">
          Correo confirmado
        </p>
      ) : (
        <form
          className="space-y-4"
          onSubmit={(event) => {
            event.preventDefault();
            void confirm();
          }}
        >
          <FormError message={error} />
          <SubmitButton busy={busy} busyLabel="Confirmando">
            Confirmar correo
          </SubmitButton>
        </form>
      )}
    </AuthShell>
  );
}
