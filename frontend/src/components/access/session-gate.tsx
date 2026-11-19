"use client";

import { BookUser, ChartColumn, ChevronDown, CircleUser, ClipboardList, HandCoins, LoaderCircle, LogOut, Menu, Package, PackageCheck, ReceiptText, ShoppingBasket, Users, Wallet, Wrench } from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useRef, useState, type ReactNode } from "react";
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

/** Thin strip that keeps the signed-in business and its daily routes at hand. Everything else waits in "Más". */
export function AccessBar() {
  const router = useRouter();
  const pathname = usePathname();
  const { business } = useActiveBusiness();
  const [commissions, setCommissions] = useState(false);
  const [workOrders, setWorkOrders] = useState(false);
  const onSales = pathname === "/";
  const [menuOpen, setMenuOpen] = useState(false);
  const menuRef = useRef<HTMLDivElement>(null);
  const itemClass = "inline-flex h-11 min-w-11 items-center justify-center gap-1.5 px-2 text-sm font-semibold hover:opacity-80";
  const labelClass = "sr-only lg:not-sr-only";
  const current = (href: string) => (pathname === href ? "page" : undefined);

  useEffect(() => {
    if (!menuOpen) return;
    const close = (event: MouseEvent | KeyboardEvent) => {
      if (event instanceof KeyboardEvent ? event.key === "Escape" : !menuRef.current?.contains(event.target as Node)) setMenuOpen(false);
    };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", close);
    return () => {
      document.removeEventListener("mousedown", close);
      document.removeEventListener("keydown", close);
    };
  }, [menuOpen]);

  useEffect(() => {
    if (!business) return;
    let active = true;
    api.capabilities(business.id).then(
      (capabilities) => {
        if (!active) return;
        setCommissions(capabilities.enabled.includes("STAFF_COMMISSIONS"));
        setWorkOrders(capabilities.enabled.includes("WORK_ORDERS"));
      },
      () => undefined,
    );
    return () => {
      active = false;
    };
  }, [business]);

  const signOut = async () => {
    await api.logout().catch(() => undefined);
    router.replace("/ingresar");
  };

  const secondary = [
    { href: "/reportes", label: "Reportes", icon: <ChartColumn className="size-4" aria-hidden /> },
    ...(workOrders ? [{ href: "/ordenes", label: "Órdenes de trabajo", icon: <Wrench className="size-4" aria-hidden /> }] : []),
    ...(commissions ? [{ href: "/comisiones", label: "Comisiones", icon: <HandCoins className="size-4" aria-hidden /> }] : []),
    { href: "/equipo", label: "Equipo", icon: <Users className="size-4" aria-hidden /> },
    { href: "/cuenta", label: "Mi cuenta", icon: <CircleUser className="size-4" aria-hidden /> },
  ];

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
        <Link href="/ventas" aria-current={current("/ventas")} className={itemClass}>
          <ReceiptText className="size-4" aria-hidden />
          <span className={labelClass}>Ventas</span>
        </Link>
        <Link href="/caja" aria-current={current("/caja")} className={itemClass}>
          <Wallet className="size-4" aria-hidden />
          <span className={labelClass}>Caja</span>
        </Link>
        <Link href="/productos" aria-current={current("/productos")} className={itemClass}>
          <Package className="size-4" aria-hidden />
          <span className={labelClass}>Productos</span>
        </Link>
        <Link href="/clientes" aria-current={current("/clientes")} className={itemClass}>
          <BookUser className="size-4" aria-hidden />
          <span className={labelClass}>Clientes</span>
        </Link>
        <Link href="/separados" aria-current={current("/separados")} className={`${itemClass} max-sm:hidden`}>
          <PackageCheck className="size-4" aria-hidden />
          <span className={labelClass}>Separados</span>
        </Link>
        <Link href="/compras" aria-current={current("/compras")} className={`${itemClass} max-sm:hidden`}>
          <ClipboardList className="size-4" aria-hidden />
          <span className={labelClass}>Compras</span>
        </Link>
        <div ref={menuRef} className="relative">
          <button type="button" aria-expanded={menuOpen} aria-controls="more-routes" onClick={() => setMenuOpen((open) => !open)} className={itemClass}>
            <Menu className="size-4" aria-hidden />
            <span className={labelClass}>Más</span>
          </button>
          {menuOpen && (
            <div id="more-routes" className="absolute top-full right-0 z-50 mt-1 w-48 overflow-hidden rounded-xl bg-shelf-raised py-1 text-ink shadow-float">
              <Link
                href="/separados"
                aria-current={current("/separados")}
                onClick={() => setMenuOpen(false)}
                className="flex h-12 items-center gap-3 px-4 font-semibold hover:bg-well sm:hidden"
              >
                <PackageCheck className="size-4" aria-hidden />
                Separados
              </Link>
              <Link
                href="/compras"
                aria-current={current("/compras")}
                onClick={() => setMenuOpen(false)}
                className="flex h-12 items-center gap-3 px-4 font-semibold hover:bg-well sm:hidden"
              >
                <ClipboardList className="size-4" aria-hidden />
                Compras
              </Link>
              {secondary.map((item) => (
                <Link
                  key={item.href}
                  href={item.href}
                  aria-current={current(item.href)}
                  onClick={() => setMenuOpen(false)}
                  className="flex h-12 items-center gap-3 px-4 font-semibold hover:bg-well"
                >
                  {item.icon}
                  {item.label}
                </Link>
              ))}
              <button type="button" onClick={signOut} className="flex h-12 w-full items-center gap-3 border-t border-rule px-4 text-left font-semibold hover:bg-well">
                <LogOut className="size-4" aria-hidden />
                Salir
              </button>
            </div>
          )}
        </div>
      </div>
    </nav>
  );
}
