"use client";

import { LoaderCircle } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { isUnreachable } from "@/domain/offline";
import { api, ApiError, errorMessage, type Me } from "@/lib/api";
import { forgetPerson, rememberedPerson, rememberPerson } from "@/lib/remembered-person";
import { ActiveBusinessProvider } from "@/state/active-business";

/** Shows its content only to a signed-in person who already replaced a temporary password. */
export function SessionGate({ children }: { children: (me: Me) => ReactNode }) {
  const router = useRouter();
  const [me, setMe] = useState<Me | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let active = true;
    api
      .me()
      .then((person) => {
        if (!active) return;
        if (person.mustChangePassword) router.replace("/cambiar-clave");
        else {
          rememberPerson(person);
          setMe(person);
        }
      })
      .catch((failure: unknown) => {
        if (!active) return;
        if (failure instanceof ApiError && failure.status === 401) {
          forgetPerson();
          router.replace("/ingresar");
          return;
        }
        // Without internet, whoever already signed in on this device keeps working; the server checks again on reconnect.
        const remembered = isUnreachable(failure) ? rememberedPerson() : null;
        if (remembered) setMe(remembered);
        else setError(errorMessage(failure));
      });
    return () => {
      active = false;
    };
  }, [router, attempt]);

  if (error) {
    return (
      <main className="grid min-h-dvh place-items-center px-4 text-center">
        <div>
          <p className="font-display text-2xl font-semibold tracking-tight">Sin conexión</p>
          <p className="mt-2 max-w-sm text-ink-mid">{error}</p>
          <button
            type="button"
            onClick={() => {
              setError(null);
              setAttempt(attempt + 1);
            }}
            className="mt-4 h-12 rounded-xl bg-ink px-6 font-semibold text-counter"
          >
            Reintentar
          </button>
        </div>
      </main>
    );
  }

  if (!me) {
    return (
      <main className="grid min-h-dvh place-items-center" aria-busy="true">
        <LoaderCircle className="size-7 animate-spin text-ink-soft" aria-label="Cargando" />
      </main>
    );
  }
  return <ActiveBusinessProvider businesses={me.businesses}>{children(me)}</ActiveBusinessProvider>;
}

/** The frame of every signed-in screen now lives in the shell. */
export { AccessBar } from "@/components/shell/app-shell";
