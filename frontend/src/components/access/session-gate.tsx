"use client";

import { CircleUser, LoaderCircle, LogOut, ShoppingBasket, Users } from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { api, ApiError, errorMessage, type Me } from "@/lib/api";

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
        else setMe(person);
      })
      .catch((failure: unknown) => {
        if (!active) return;
        if (failure instanceof ApiError && failure.status === 401) router.replace("/ingresar");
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
          <p className="font-display text-4xl font-black uppercase">Sin conexión</p>
          <p className="mt-2 max-w-sm text-ink-mid">{error}</p>
          <button
            type="button"
            onClick={() => {
              setError(null);
              setAttempt(attempt + 1);
            }}
            className="mt-4 h-12 rounded-xl bg-ink px-6 font-bold text-counter"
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
  return children(me);
}

/** Thin strip that keeps the signed-in business and its main routes at hand. */
export function AccessBar({ me }: { me: Me }) {
  const router = useRouter();
  const pathname = usePathname();
  const onSales = pathname === "/";
  const itemClass = "inline-flex h-11 min-w-11 items-center justify-center gap-1.5 px-2 text-sm font-semibold hover:opacity-80";
  const labelClass = "sr-only sm:not-sr-only";

  const signOut = async () => {
    await api.logout().catch(() => undefined);
    router.replace("/ingresar");
  };

  return (
    <nav aria-label="Cuenta" className="flex items-center justify-between gap-2 bg-ink px-4 text-counter sm:px-6">
      <p className="min-w-0 truncate text-sm font-semibold">{me.businesses[0]?.tradeName ?? "Mi negocio"}</p>
      <div className="flex shrink-0 items-center">
        {!onSales && (
          <Link href="/" className={itemClass}>
            <ShoppingBasket className="size-4" aria-hidden />
            <span className={labelClass}>Vender</span>
          </Link>
        )}
        <Link href="/equipo" aria-current={pathname === "/equipo" ? "page" : undefined} className={itemClass}>
          <Users className="size-4" aria-hidden />
          <span className={labelClass}>Equipo</span>
        </Link>
        <Link href="/cuenta" aria-current={pathname === "/cuenta" ? "page" : undefined} className={itemClass}>
          <CircleUser className="size-4" aria-hidden />
          <span className={labelClass}>Mi cuenta</span>
        </Link>
        <button type="button" onClick={signOut} className={itemClass}>
          <LogOut className="size-4" aria-hidden />
          <span className={labelClass}>Salir</span>
        </button>
      </div>
    </nav>
  );
}
