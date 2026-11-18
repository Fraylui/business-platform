"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { api, errorMessage } from "@/lib/api";
import { AuthShell } from "./auth-shell";
import { FormError, PasswordField, PhoneField, SubmitButton } from "./fields";

export function LoginForm() {
  const router = useRouter();
  const [phone, setPhone] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [phoneError, setPhoneError] = useState<string>();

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
      await api.login(phone, password);
      router.replace("/");
    } catch (failure) {
      setError(errorMessage(failure));
      setBusy(false);
    }
  };

  return (
    <AuthShell
      sign="Abre tu mostrador"
      lead="Ingresa con tu celular y sigue vendiendo donde te quedaste."
      ticketLabel="INICIAR SESIÓN"
      footer={
        <p className="text-ink-mid">
          ¿Tu negocio aún no está aquí?{" "}
          <Link href="/registro" className="inline-block py-3 font-bold text-ink underline underline-offset-4">
            Regístralo
          </Link>
        </p>
      }
    >
      <form onSubmit={submit} className="space-y-4" noValidate>
        <PhoneField value={phone} onChange={setPhone} error={phoneError} />
        <PasswordField label="Contraseña" value={password} onChange={setPassword} autoComplete="current-password" />
        <FormError message={error} />
        <SubmitButton busy={busy} busyLabel="Ingresando">
          Ingresar
        </SubmitButton>
        <Link href="/recuperar" className="mx-auto flex h-11 w-fit items-center font-semibold text-paper-ink-soft underline underline-offset-4 hover:text-paper-ink">
          Olvidé mi contraseña
        </Link>
      </form>
    </AuthShell>
  );
}
