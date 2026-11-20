"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { api, ApiError, errorMessage } from "@/lib/api";
import { AuthShell } from "./auth-shell";
import { Field, FormError, PasswordField, PhoneField, SubmitButton } from "./fields";

export function LoginForm() {
  const router = useRouter();
  const [phone, setPhone] = useState("");
  const [password, setPassword] = useState("");
  const [challengeToken, setChallengeToken] = useState<string | null>(null);
  const [code, setCode] = useState("");
  const [usingRecoveryCode, setUsingRecoveryCode] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [phoneError, setPhoneError] = useState<string>();

  const submitPassword = async (event: FormEvent) => {
    event.preventDefault();
    if (!/^9\d{8}$/.test(phone)) {
      setPhoneError("Escribe tu celular de 9 dígitos.");
      return;
    }
    setPhoneError(undefined);
    setBusy(true);
    setError(null);
    try {
      const challenge = await api.login(phone, password);
      if (challenge) {
        setChallengeToken(challenge.challengeToken);
        setPassword("");
        setBusy(false);
      } else {
        router.replace("/inicio");
      }
    } catch (failure) {
      setError(errorMessage(failure));
      setBusy(false);
    }
  };

  const submitCode = async (event: FormEvent) => {
    event.preventDefault();
    if (!challengeToken) return;
    setBusy(true);
    setError(null);
    try {
      await api.completeTwoStepLogin(challengeToken, code.trim());
      router.replace("/inicio");
    } catch (failure) {
      setError(errorMessage(failure));
      setCode("");
      setBusy(false);
      if (failure instanceof ApiError && failure.code === "TWO_STEP_EXPIRED") setChallengeToken(null);
    }
  };

  return (
    <AuthShell
      sign="Abre tu mostrador"
      lead={challengeToken ? "Falta un paso para proteger tu negocio." : "Ingresa con tu celular y sigue vendiendo donde te quedaste."}
      ticketLabel={challengeToken ? "VERIFICACIÓN EN DOS PASOS" : "INICIAR SESIÓN"}
      footer={
        <p className="text-ink-mid">
          ¿Tu negocio aún no está aquí?{" "}
          <Link href="/registro" className="inline-block py-3 font-semibold text-ink underline underline-offset-4">
            Regístralo
          </Link>
        </p>
      }
    >
      {challengeToken ? (
        <form onSubmit={submitCode} className="space-y-4" noValidate>
          <Field
            key={usingRecoveryCode ? "recovery" : "app"}
            label={usingRecoveryCode ? "Código de recuperación" : "Código de 6 dígitos"}
            hint={usingRecoveryCode ? "Cada código sirve una sola vez." : "Míralo en tu aplicación de autenticación."}
            value={code}
            onChange={(event) => setCode(usingRecoveryCode ? event.target.value : event.target.value.replace(/\D/g, "").slice(0, 6))}
            inputMode={usingRecoveryCode ? "text" : "numeric"}
            autoComplete="one-time-code"
            maxLength={usingRecoveryCode ? 40 : 6}
            autoFocus
          />
          <FormError message={error} />
          <SubmitButton busy={busy} busyLabel="Verificando">
            Verificar
          </SubmitButton>
          <button
            type="button"
            onClick={() => {
              setUsingRecoveryCode(!usingRecoveryCode);
              setCode("");
              setError(null);
            }}
            className="mx-auto flex h-11 w-fit items-center font-semibold text-paper-ink-soft underline underline-offset-4 hover:text-paper-ink"
          >
            {usingRecoveryCode ? "Usar mi aplicación" : "Perdí mi teléfono"}
          </button>
        </form>
      ) : (
        <form onSubmit={submitPassword} className="space-y-4" noValidate>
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
      )}
    </AuthShell>
  );
}
