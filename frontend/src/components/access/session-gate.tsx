"use client";

import { ChevronDown, CircleUser, LoaderCircle, LogOut, Package, ReceiptText, ShoppingBasket, Users, Wallet } from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { api, ApiError, errorMessage, type Me } from "@/lib/api";
import { ActiveBusinessProvider, useActiveBusiness } from "@/state/active-business";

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
  return <ActiveBusinessProvider businesses={me.businesses}>{children(me)}</ActiveBusinessProvider>;
}

/** Only people who work in several businesses have something to choose. */
function BusinessName() {
  const { business, businesses, select } = useActiveBusiness();
  if (businesses.length < 2) {
    return <p className="min-w-0 truncate text-sm font-semibold">{business?.tradeName ?? "Mi negocio"}</p>;
  }
  return (
    <div className="relative max-w-72 min-w-0 flex-1">
      <select
        aria-label="Negocio activo"
        value={business?.id}
        onChange={(event) => select(event.target.value)}
        className="h-11 w-full cursor-pointer appearance-none truncate bg-ink pr-7 text-sm font-semibold text-counter outline-offset-2 focus-visible:outline-2 focus-visible:outline-counter"
      >
        {businesses.map((option) => (
          <option key={option.id} value={option.id}>
            {option.tradeName}
          </option>
        ))}
      </select>
      <ChevronDown className="pointer-events-none absolute top-1/2 right-1 size-4 -translate-y-1/2" aria-hidden />
    </div>
  );
}

/** Thin strip that keeps the signed-in business and its main routes at hand. */
export function AccessBar() {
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
      <BusinessName />
      <div className="flex shrink-0 items-center">
        {!onSales && (
          <Link href="/" className={itemClass}>
            <ShoppingBasket className="size-4" aria-hidden />
            <span className={labelClass}>Vender</span>
          </Link>
        )}
        <Link href="/ventas" aria-current={pathname === "/ventas" ? "page" : undefined} className={itemClass}>
          <ReceiptText className="size-4" aria-hidden />
          <span className={labelClass}>Ventas</span>
        </Link>
        <Link href="/caja" aria-current={pathname === "/caja" ? "page" : undefined} className={itemClass}>
          <Wallet className="size-4" aria-hidden />
          <span className={labelClass}>Caja</span>
        </Link>
        <Link href="/productos" aria-current={pathname === "/productos" ? "page" : undefined} className={itemClass}>
          <Package className="size-4" aria-hidden />
          <span className={labelClass}>Productos</span>
        </Link>
        <Link href="/equipo" aria-current={pathname === "/equipo" ? "page" : undefined} className={itemClass}>
          <Users className="size-4" aria-hidden />
          <span className={labelClass}>Equipo</span>
        </Link>
        <Link href="/cuenta" aria-current={pathname === "/cuenta" ? "page" : undefined} className={itemClass}>
          <CircleUser className="size-4" aria-hidden />
          <span className={labelClass}>Mi cuenta</span>
        </Link>
        <button type="button" onClick={signOut} className={`${itemClass} max-sm:hidden`}>
          <LogOut className="size-4" aria-hidden />
          <span className={labelClass}>Salir</span>
        </button>
      </div>
    </nav>
  );
}
