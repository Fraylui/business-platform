"use client";

import { ArrowLeftRight, Bell, ChefHat, House, BookUser, CalendarDays, ChartColumn, ChevronsUpDown, CircleUser, ClipboardList, FileText, HandCoins, Landmark, LayoutGrid, LogOut, Monitor, Moon, Package, PackageCheck, ReceiptText, Search, Settings2, ShoppingBasket, Sun, Users, UtensilsCrossed, Wallet, Wrench, X, type LucideIcon } from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  useSyncExternalStore,
} from "react";
import { api } from "@/lib/api";
import { forgetPerson } from "@/lib/remembered-person";
import { seesOverview } from "@/domain/home";
import { formatMoney } from "@/domain/money";
import { SubscriptionBanner } from "@/components/shell/subscription-banner";
import { useActiveBusiness } from "@/state/active-business";
import { CommandPalette, type Command } from "./command-palette";
import { applyAccent, applyTheme, readTheme, type ThemeChoice } from "./theme";

interface Destination {
  href: string;
  label: string;
  icon: LucideIcon;
  keywords?: string;
}

interface Section {
  title: string;
  items: Destination[];
}

interface Modules {
  commissions: boolean;
  workOrders: boolean;
  appointments: boolean;
  quotes: boolean;
  transfers: boolean;
  tables: boolean;
  kitchen: boolean;
  configure: boolean;
  overview: boolean;
}

const NO_MODULES: Modules = { commissions: false, workOrders: false, appointments: false, quotes: false, transfers: false, tables: false, kitchen: false, configure: false, overview: false };

interface Alert {
  kind: string;
  title: string;
  detail: string;
  link: string;
  count: number;
}

interface DayFigure {
  totalCents: number;
  count: number;
  onlyMine: boolean;
}

/** Where people go, grouped by the work they do. Optional modules appear only where the business uses them. */
function sectionsFor({ commissions, workOrders, appointments, quotes, transfers, tables, kitchen, configure, overview }: Modules): Section[] {
  return [
    {
      title: "Operación",
      items: [
        ...(overview
          ? [
              {
                href: "/inicio",
                label: "Inicio",
                icon: House,
                keywords: "resumen hoy dia panel avisos",
              },
            ]
          : []),
        {
          href: "/",
          label: "Vender",
          icon: ShoppingBasket,
          keywords: "mostrador cobrar caja venta nueva",
        },
        ...(tables
          ? [
              {
                href: "/mesas",
                label: "Mesas",
                icon: UtensilsCrossed,
                keywords: "mozo pedidos cuenta para llevar comida restaurante",
              },
            ]
          : []),
        ...(kitchen
          ? [
              {
                href: "/cocina",
                label: "Cocina",
                icon: ChefHat,
                keywords: "comandas pedidos listo platos",
              },
            ]
          : []),
        {
          href: "/ventas",
          label: "Ventas",
          icon: ReceiptText,
          keywords: "dia devoluciones anular tickets",
        },
        {
          href: "/caja",
          label: "Caja",
          icon: Wallet,
          keywords: "efectivo abrir cerrar gastos",
        },
        ...(quotes
          ? [
              {
                href: "/ventas/proformas",
                label: "Proformas",
                icon: FileText,
                keywords: "cotizacion presupuesto mayorista precio",
              },
            ]
          : []),
        {
          href: "/separados",
          label: "Separados",
          icon: PackageCheck,
          keywords: "reservas abonos",
        },
        ...(appointments
          ? [
              {
                href: "/agenda",
                label: "Agenda",
                icon: CalendarDays,
                keywords: "citas reservas turnos barbero",
              },
            ]
          : []),
        ...(workOrders
          ? [
              {
                href: "/ordenes",
                label: "Órdenes de trabajo",
                icon: Wrench,
                keywords: "taller reparacion presupuesto",
              },
            ]
          : []),
      ],
    },
    {
      title: "Catálogo",
      items: [
        {
          href: "/productos",
          label: "Productos",
          icon: Package,
          keywords: "inventario stock precios lotes",
        },
        ...(transfers
          ? [
              {
                href: "/traspasos",
                label: "Traspasos",
                icon: ArrowLeftRight,
                keywords: "sucursales enviar recibir mercaderia traslado",
              },
            ]
          : []),
        {
          href: "/compras",
          label: "Compras",
          icon: ClipboardList,
          keywords: "proveedores deudas facturas",
        },
      ],
    },
    {
      title: "Personas",
      items: [
        {
          href: "/clientes",
          label: "Clientes",
          icon: BookUser,
          keywords: "fiado deudas cobrar",
        },
        {
          href: "/equipo",
          label: "Equipo",
          icon: Users,
          keywords: "trabajadores roles permisos",
        },
        ...(commissions
          ? [
              {
                href: "/comisiones",
                label: "Comisiones",
                icon: HandCoins,
                keywords: "pagos personal",
              },
            ]
          : []),
      ],
    },
    {
      title: "Análisis",
      items: [
        {
          href: "/reportes",
          label: "Reportes",
          icon: ChartColumn,
          keywords: "ganancia mas vendido excel",
        },
        ...(configure
          ? [
              {
                href: "/mi-mes-sunat",
                label: "Tu mes con SUNAT",
                icon: Landmark,
                keywords: "impuestos igv renta declarar contador vencimiento",
              },
            ]
          : []),
        {
          href: "/avisos",
          label: "Avisos",
          icon: Bell,
          keywords: "alertas notificaciones celular resumen stock",
        },
      ],
    },
    ...(configure
      ? [
          {
            title: "Negocio",
            items: [
              {
                href: "/ajustes",
                label: "Ajustes",
                icon: Settings2,
                keywords: "color marca apariencia configurar",
              },
            ],
          },
        ]
      : []),
  ];
}

const MOBILE_TABS = ["/", "/ventas", "/caja", "/productos"];

const WIDE = "(min-width: 64rem)";
function subscribeWide(onChange: () => void) {
  const query = window.matchMedia(WIDE);
  query.addEventListener("change", onChange);
  return () => query.removeEventListener("change", onChange);
}

/** True on a computer-sized screen; the frame changes shape at the same width as the layout. */
function useWideScreen(): boolean {
  return useSyncExternalStore(
    subscribeWide,
    () => window.matchMedia(WIDE).matches,
    () => false,
  );
}

/**
 * The frame of every screen: a calm side menu on a computer and a bottom bar on a phone, with search (Ctrl + K), alerts,
 * theme and account always one step away. The content leads; the frame stays quiet.
 */
export function AccessBar() {
  const router = useRouter();
  const pathname = usePathname();
  const { business, businesses, select } = useActiveBusiness();
  // Everything the frame loads carries the business it belongs to, so a switch never shows the previous one's data.
  const [frame, setFrame] = useState<{ businessId: string; modules: Modules; branchId: string | null } | null>(null);
  const [pulse, setPulse] = useState<{ key: string; alerts: Alert[]; today: DayFigure | null } | null>(null);
  const [palette, setPalette] = useState(false);
  const [more, setMore] = useState(false);
  const [bell, setBell] = useState(false);
  // The frame mounts only after the session loads in the browser, so the saved choice is readable here.
  const [theme, setTheme] = useState<ThemeChoice>(readTheme);
  const wide = useWideScreen();

  useEffect(() => {
    if (!business) return;
    let active = true;
    Promise.all([
      api.capabilities(business.id).catch(() => ({ enabled: [] as string[] })),
      api.access(business.id),
      api.branches(business.id),
    ]).then(
      ([capabilities, access, branches]) => {
        if (!active) return;
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        setFrame({
          businessId: business.id,
          modules: {
            commissions: capabilities.enabled.includes("STAFF_COMMISSIONS"),
            workOrders: capabilities.enabled.includes("WORK_ORDERS"),
            appointments: capabilities.enabled.includes("APPOINTMENTS"),
            transfers: branches.length > 1 && (access.owner || "STOCK_TRANSFER" in access.permissions),
            tables:
              (capabilities.enabled.includes("TABLE_SERVICE") || capabilities.enabled.includes("TAKEAWAY_ORDERS")) &&
              (access.owner || "TABLES_SERVE" in access.permissions || "SALES_SELL" in access.permissions),
            kitchen:
              (capabilities.enabled.includes("KITCHEN_SCREEN") || capabilities.enabled.includes("KITCHEN_TICKET")) &&
              (access.owner || "KITCHEN_VIEW" in access.permissions),
            quotes: capabilities.enabled.includes("WHOLESALE") && (access.owner || "QUOTES_CREATE" in access.permissions || "SALES_SELL" in access.permissions),
            configure: access.owner || "BUSINESS_CONFIGURE" in access.permissions,
            overview: seesOverview(access),
          },
          branchId: (allowed.find((branch) => branch.main) ?? allowed[0])?.id ?? null,
        });
      },
      () => active && setFrame({ businessId: business.id, modules: NO_MODULES, branchId: null }),
    );
    return () => {
      active = false;
    };
  }, [business]);

  // The day's figure and the alerts follow the person around, refreshed at most every 30 seconds.
  const place = frame && business && frame.businessId === business.id ? frame : null;
  const pulseKey = place?.branchId ? `${place.businessId}|${place.branchId}` : null;
  const lastPulse = useRef<{ key: string; at: number } | null>(null);
  useEffect(() => {
    if (!place?.branchId || !pulseKey) return;
    const last = lastPulse.current;
    if (last && last.key === pulseKey && Date.now() - last.at < 30_000) return;
    let active = true;
    const { businessId, branchId } = place;
    Promise.all([
      api.daySales(businessId, branchId).then(
        // Whoever cannot see money gets no summary; the frame then shows no day figure.
        (day) => {
          const summary = day.summary as typeof day.summary | null;
          return summary ? { totalCents: summary.totalCents, count: summary.count, onlyMine: day.onlyMine } : null;
        },
        () => null,
      ),
      api.alerts(businessId, branchId).then(
        (list) => list.alerts,
        () => [] as Alert[],
      ),
    ]).then(([today, alerts]) => {
      if (!active) return;
      lastPulse.current = { key: pulseKey, at: Date.now() };
      setPulse({ key: pulseKey, alerts, today });
    });
    return () => {
      active = false;
    };
  }, [place, pulseKey, pathname]);

  const modules = place?.modules ?? NO_MODULES;
  const shown = pulse && pulse.key === pulseKey ? pulse : null;
  const alerts = useMemo(() => shown?.alerts ?? [], [shown]);
  const today = shown?.today ?? null;

  useEffect(() => {
    if (!business) return;
    let active = true;
    api.appearance(business.id).then(
      (appearance) => active && applyAccent(appearance.accent),
      () => active && applyAccent("PLATFORM"),
    );
    return () => {
      active = false;
    };
  }, [business]);

  useEffect(() => {
    if (!more) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") setMore(false);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [more]);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        setPalette((open) => !open);
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const sections = useMemo(
    () =>
      sectionsFor(modules),
    [modules],
  );
  const isCurrent = (href: string) =>
    href === "/" ? pathname === "/" : pathname.startsWith(href);
  // Alerts point at screens; the menu shows how many things wait on each one.
  const waiting = useMemo(() => {
    const counts = new Map<string, number>();
    alerts.forEach((alert) => {
      const path = alert.link.split("?")[0];
      counts.set(path, (counts.get(path) ?? 0) + Math.max(alert.count, 1));
    });
    return counts;
  }, [alerts]);

  const signOut = useCallback(async () => {
    await api.logout().catch(() => undefined);
    forgetPerson();
    // The next person at a shared counter starts in the platform's own color, not this business's.
    applyAccent("PLATFORM");
    router.replace("/ingresar");
  }, [router]);

  const chooseTheme = (choice: ThemeChoice) => {
    setTheme(choice);
    applyTheme(choice);
  };

  const commands: Command[] = useMemo(
    () => [
      ...sections.flatMap((section) =>
        section.items.map((item) => ({
          id: item.href,
          label: `Ir a ${item.label}`,
          group: section.title,
          keywords: item.keywords,
          icon: item.icon,
          run: () => router.push(item.href),
        })),
      ),
      {
        id: "account",
        label: "Mi cuenta",
        group: "Cuenta",
        keywords: "clave contraseña correo seguridad",
        icon: CircleUser,
        run: () => router.push("/cuenta"),
      },
      {
        id: "theme-light",
        label: "Usar tema claro",
        group: "Apariencia",
        keywords: "luz blanco",
        icon: Sun,
        run: () => chooseTheme("light"),
      },
      {
        id: "theme-dark",
        label: "Usar tema oscuro",
        group: "Apariencia",
        keywords: "noche negro",
        icon: Moon,
        run: () => chooseTheme("dark"),
      },
      {
        id: "theme-system",
        label: "Tema como el dispositivo",
        group: "Apariencia",
        keywords: "automatico sistema",
        icon: Monitor,
        run: () => chooseTheme("system"),
      },
      {
        id: "sign-out",
        label: "Salir",
        group: "Cuenta",
        keywords: "cerrar sesion",
        icon: LogOut,
        run: () => void signOut(),
      },
    ],
    [sections, router, signOut],
  );

  return (
    <>
      {wide && (
        <aside
          className="app-sidebar fixed inset-y-0 left-0 z-30 flex w-62 flex-col border-r border-rule bg-counter"
          aria-label="Menú"
        >
          <div className="flex items-center gap-1 px-3 pt-3">
            <BusinessSwitcher
              name={business?.tradeName ?? "Mi negocio"}
              businesses={businesses}
              current={business?.id}
              onSelect={select}
            />
            <AlertsButton
              alerts={alerts}
              open={bell}
              onToggle={() => setBell((open) => !open)}
              onClose={() => setBell(false)}
              align="left"
            />
          </div>
          {today && <DayTape {...today} active={isCurrent("/ventas")} />}
          <button
            type="button"
            onClick={() => setPalette(true)}
            className="mx-3 mt-4 flex h-9 items-center gap-2 rounded-md bg-well px-2.5 text-sm text-ink-soft transition-colors hover:text-ink"
          >
            <Search className="size-4" aria-hidden />
            <span className="flex-1 text-left">Ir a…</span>
            <kbd className="font-mono text-[11px] text-ink-faint">Ctrl K</kbd>
          </button>
          <nav
            aria-label="Principal"
            className="no-scrollbar mt-1 flex-1 overflow-y-auto pb-4"
          >
            {sections.map((section) => (
              <div key={section.title} className="mt-4">
                <p className="px-5 pb-1 font-mono text-[10.5px] font-medium tracking-[0.12em] text-ink-faint uppercase">
                  {section.title}
                </p>
                <ul>
                  {section.items.map((item) => {
                    const active = isCurrent(item.href);
                    const Icon = item.icon;
                    const pending = waiting.get(item.href) ?? 0;
                    return (
                      <li key={item.href}>
                        <Link
                          href={item.href}
                          aria-current={active ? "page" : undefined}
                          className={`relative flex h-9 items-center gap-3 pr-4 pl-5 text-[14px] transition-colors ${
                            active
                              ? "bg-well font-medium text-ink before:absolute before:inset-y-1.5 before:left-0 before:w-[3px] before:rounded-r-full before:bg-sign"
                              : "text-ink-mid hover:bg-well/60 hover:text-ink"
                          }`}
                        >
                          <Icon
                            className={`size-[17px] shrink-0 ${active ? "text-ink" : "text-ink-soft"}`}
                            strokeWidth={1.75}
                            aria-hidden
                          />
                          <span className="flex-1 truncate">{item.label}</span>
                          {pending > 0 && (
                            <span
                              className="font-mono text-xs font-medium text-warn tabular"
                              aria-label={`${pending} por atender`}
                            >
                              {pending}
                            </span>
                          )}
                        </Link>
                      </li>
                    );
                  })}
                </ul>
              </div>
            ))}
          </nav>
          <div className="flex items-center gap-1 border-t border-rule px-3 py-2.5">
            <Link
              href="/cuenta"
              aria-label="Mi cuenta"
              aria-current={isCurrent("/cuenta") ? "page" : undefined}
              className="flex h-9 min-w-0 flex-1 items-center gap-2 rounded-md px-2 text-[13px] whitespace-nowrap text-ink-mid transition-colors hover:bg-well hover:text-ink"
            >
              <CircleUser
                className="size-4 shrink-0"
                strokeWidth={1.75}
                aria-hidden
              />
              <span className="truncate" aria-hidden>
                Cuenta
              </span>
            </Link>
            <ThemeSwitch value={theme} onChange={chooseTheme} />
            <button
              type="button"
              aria-label="Salir"
              title="Salir"
              onClick={() => void signOut()}
              className="grid size-9 place-items-center rounded-md text-ink-soft transition-colors hover:bg-well hover:text-ink"
            >
              <LogOut className="size-4" strokeWidth={1.75} aria-hidden />
            </button>
          </div>
        </aside>
      )}

      {!wide && (
        <header className="app-topbar sticky top-0 z-30 flex h-14 items-center gap-2 border-b border-rule bg-counter/90 px-4 backdrop-blur">
          <BusinessSwitcher
            name={business?.tradeName ?? "Mi negocio"}
            businesses={businesses}
            current={business?.id}
            onSelect={select}
          />
          <button
            type="button"
            aria-label="Ir a…"
            onClick={() => setPalette(true)}
            className="grid size-10 shrink-0 place-items-center rounded-lg text-ink-mid hover:bg-well"
          >
            <Search className="size-5" aria-hidden />
          </button>
          <AlertsButton
            alerts={alerts}
            open={bell}
            onToggle={() => setBell((open) => !open)}
            onClose={() => setBell(false)}
            align="right"
          />
          {pathname === "/" && (
            <button
              type="button"
              aria-label="Más"
              onClick={() => setMore(true)}
              className="grid size-10 shrink-0 place-items-center rounded-lg text-ink-mid hover:bg-well"
            >
              <LayoutGrid className="size-5" aria-hidden />
            </button>
          )}
        </header>
      )}

      {!wide && pathname !== "/" && (
        <nav
          aria-label="Accesos rápidos"
          className="app-bottom-nav fixed inset-x-0 bottom-0 z-30 border-t border-rule bg-counter/95 pb-[env(safe-area-inset-bottom)] backdrop-blur"
        >
          <ul className="grid grid-cols-5">
            {MOBILE_TABS.map((href) => {
              const item = sections
                .flatMap((section) => section.items)
                .find((entry) => entry.href === href);
              if (!item) return null;
              const Icon = item.icon;
              const active = isCurrent(href);
              return (
                <li key={href}>
                  <Link
                    href={href}
                    aria-current={active ? "page" : undefined}
                    className={`flex h-16 flex-col items-center justify-center gap-1 text-[11px] font-medium ${active ? "text-sign" : "text-ink-soft"}`}
                  >
                    <Icon className="size-5" aria-hidden />
                    {item.label}
                  </Link>
                </li>
              );
            })}
            <li>
              <button
                type="button"
                onClick={() => setMore(true)}
                className="flex h-16 w-full flex-col items-center justify-center gap-1 text-[11px] font-medium text-ink-soft"
              >
                <LayoutGrid className="size-5" aria-hidden />
                Más
              </button>
            </li>
          </ul>
        </nav>
      )}

      {more && (
        <div
          className="fixed inset-0 z-50 lg:hidden"
          role="dialog"
          aria-modal="true"
          aria-label="Todo el menú"
        >
          <button
            type="button"
            aria-label="Cerrar menú"
            className="absolute inset-0 bg-scrim"
            onClick={() => setMore(false)}
          />
          <div className="absolute inset-x-0 bottom-0 max-h-[85dvh] overflow-y-auto rounded-t-2xl bg-shelf-raised p-4 pb-[max(1rem,env(safe-area-inset-bottom))] shadow-float">
            <div className="mb-2 flex items-center justify-between">
              <p className="font-semibold">Todo</p>
              <button
                type="button"
                aria-label="Cerrar"
                onClick={() => setMore(false)}
                className="grid size-10 place-items-center rounded-lg hover:bg-well"
              >
                <X className="size-5" aria-hidden />
              </button>
            </div>
            {sections.map((section) => (
              <div key={section.title} className="mt-3">
                <p className="pb-1 text-xs font-medium text-ink-faint">
                  {section.title}
                </p>
                <div className="grid grid-cols-3 gap-2">
                  {section.items.map((item) => {
                    const Icon = item.icon;
                    return (
                      <Link
                        key={item.href}
                        href={item.href}
                        onClick={() => setMore(false)}
                        aria-current={isCurrent(item.href) ? "page" : undefined}
                        className="flex min-h-20 flex-col items-center justify-center gap-1.5 rounded-xl border border-rule bg-shelf px-1 text-center text-xs font-medium"
                      >
                        <Icon className="size-5 text-ink-mid" aria-hidden />
                        {item.label}
                      </Link>
                    );
                  })}
                </div>
              </div>
            ))}
            <div className="mt-4 border-t border-rule pt-3">
              <ThemeSwitch value={theme} onChange={chooseTheme} />
              <div className="mt-2 grid grid-cols-2 gap-2">
                <Link
                  href="/cuenta"
                  onClick={() => setMore(false)}
                  className="flex h-12 items-center justify-center gap-2 rounded-xl border border-rule font-medium"
                >
                  <CircleUser className="size-4" aria-hidden />
                  Mi cuenta
                </Link>
                <button
                  type="button"
                  onClick={() => void signOut()}
                  className="flex h-12 items-center justify-center gap-2 rounded-xl border border-rule font-medium"
                >
                  <LogOut className="size-4" aria-hidden />
                  Salir
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      <CommandPalette
        open={palette}
        onClose={() => setPalette(false)}
        commands={commands}
      />
      {business && <SubscriptionBanner businessId={business.id} />}
    </>
  );
}

const dayLabel = new Intl.DateTimeFormat("es-PE", {
  weekday: "short",
  day: "numeric",
  month: "short",
  timeZone: "America/Lima",
});

/** The day so far, printed like the strip that comes out of the register. Opens the day's sales. */
function DayTape({
  totalCents,
  count,
  onlyMine,
  active,
}: {
  totalCents: number;
  count: number;
  onlyMine: boolean;
  active: boolean;
}) {
  const sales = `${count} ${count === 1 ? "venta" : "ventas"}`;
  return (
    <Link
      href="/ventas"
      aria-current={active ? "page" : undefined}
      aria-label={`${onlyMine ? "Tus ventas de hoy" : "Vendido hoy"}: ${formatMoney(totalCents)}, ${sales}`}
      className="torn-paper paper-shadow mx-3 mt-3 block px-3.5 pt-3.5 pb-4 font-mono transition-transform duration-150 hover:-translate-y-px"
    >
      <span className="flex items-center justify-between text-[10.5px] tracking-[0.1em] text-paper-ink-soft uppercase">
        <span>{onlyMine ? "Tus ventas" : "Hoy"}</span>
        <span>{dayLabel.format(new Date()).replaceAll(".", "")}</span>
      </span>
      <span className="mt-2 block text-[22px] leading-none font-semibold tracking-tight tabular">
        {formatMoney(totalCents)}
      </span>
      <span className="dashed-rule mt-3 block" aria-hidden />
      <span className="mt-2 flex items-center justify-between text-[11px] text-paper-ink-soft">
        <span className="tabular">{sales}</span>
        <span aria-hidden>Ver el día →</span>
      </span>
    </Link>
  );
}

function BusinessSwitcher(props: {
  name: string;
  businesses: { id: string; tradeName: string }[];
  current?: string;
  onSelect: (id: string) => void;
}) {
  const { name, businesses, current, onSelect } = props;
  const initials = name
    .split(/\s+/)
    .slice(0, 2)
    .map((word) => word[0] ?? "")
    .join("")
    .toUpperCase();
  return (
    <div className="relative flex min-w-0 flex-1 items-center gap-2.5 rounded-md px-1.5 py-1 hover:bg-well">
      <span
        aria-hidden
        className="grid size-7 shrink-0 place-items-center rounded-[5px] bg-ink font-mono text-[11px] font-semibold text-counter"
      >
        {initials}
      </span>
      {businesses.length < 2 ? (
        <p className="min-w-0 truncate text-sm font-semibold">{name}</p>
      ) : (
        <>
          <select
            aria-label="Negocio activo"
            value={current}
            onChange={(event) => onSelect(event.target.value)}
            className="min-w-0 flex-1 cursor-pointer appearance-none truncate bg-transparent pr-5 text-sm font-semibold outline-offset-2"
          >
            {businesses.map((option) => (
              <option key={option.id} value={option.id}>
                {option.tradeName}
              </option>
            ))}
          </select>
          <ChevronsUpDown
            className="pointer-events-none absolute right-1.5 size-4 text-ink-faint"
            aria-hidden
          />
        </>
      )}
    </div>
  );
}

function AlertsButton(props: {
  alerts: {
    kind: string;
    title: string;
    detail: string;
    link: string;
    count: number;
  }[];
  open: boolean;
  onToggle: () => void;
  onClose: () => void;
  align: "left" | "right";
}) {
  const { alerts, open, onToggle, onClose, align } = props;
  const box = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!open) return;
    const close = (event: MouseEvent | KeyboardEvent) => {
      if (
        event instanceof KeyboardEvent
          ? event.key === "Escape"
          : !box.current?.contains(event.target as Node)
      )
        onClose();
    };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", close);
    return () => {
      document.removeEventListener("mousedown", close);
      document.removeEventListener("keydown", close);
    };
  }, [open, onClose]);
  return (
    <div ref={box} className="relative shrink-0">
      <button
        type="button"
        aria-label={alerts.length > 0 ? `Avisos: ${alerts.length}` : "Avisos"}
        aria-expanded={open}
        onClick={onToggle}
        className="relative grid size-10 place-items-center rounded-lg text-ink-mid hover:bg-well lg:size-9"
      >
        <Bell className="size-[18px]" aria-hidden />
        {alerts.length > 0 && (
          <span className="absolute top-1 right-1 grid min-w-4 place-items-center rounded-full bg-sign px-1 text-[10px] leading-4 font-semibold text-on-sign tabular">
            {alerts.length}
          </span>
        )}
      </button>
      {open && (
        <div
          className={`absolute top-full z-50 mt-2 w-80 max-w-[calc(100vw-2rem)] overflow-hidden rounded-xl bg-shelf-raised shadow-float ${align === "left" ? "left-0" : "right-0"}`}
        >
          <p className="border-b border-rule px-4 py-3 text-sm font-semibold">
            Avisos
          </p>
          {alerts.length === 0 ? (
            <p className="px-4 py-6 text-center text-sm text-ink-soft">
              Todo en orden. No hay nada pendiente.
            </p>
          ) : (
            <ul className="max-h-96 divide-y divide-rule overflow-y-auto">
              {alerts.map((alert) => (
                <li key={alert.kind}>
                  <Link
                    href={alert.link}
                    onClick={onClose}
                    className="block px-4 py-3 hover:bg-shelf"
                  >
                    <span className="block text-sm font-medium">
                      {alert.title}
                    </span>
                    {alert.detail && (
                      <span className="mt-0.5 block truncate text-xs text-ink-soft">
                        {alert.detail}
                      </span>
                    )}
                  </Link>
                </li>
              ))}
            </ul>
          )}
          <Link
            href="/avisos"
            onClick={onClose}
            className="flex h-11 items-center justify-center border-t border-rule text-sm font-medium text-ink-mid hover:bg-shelf hover:text-ink"
          >
            Ver avisos y ajustes
          </Link>
        </div>
      )}
    </div>
  );
}

function ThemeSwitch({
  value,
  onChange,
}: {
  value: ThemeChoice;
  onChange: (choice: ThemeChoice) => void;
}) {
  const options: { value: ThemeChoice; label: string; icon: LucideIcon }[] = [
    { value: "light", label: "Claro", icon: Sun },
    { value: "dark", label: "Oscuro", icon: Moon },
    { value: "system", label: "Automático", icon: Monitor },
  ];
  return (
    <div
      role="radiogroup"
      aria-label="Tema"
      className="flex shrink-0 items-center"
    >
      {options.map((option) => {
        const Icon = option.icon;
        const selected = value === option.value;
        return (
          <button
            key={option.value}
            type="button"
            role="radio"
            aria-checked={selected}
            aria-label={option.label}
            title={option.label}
            onClick={() => onChange(option.value)}
            className={`grid size-8 place-items-center rounded-md transition-colors ${selected ? "bg-well text-ink" : "text-ink-faint hover:text-ink"}`}
          >
            <Icon className="size-3.5" aria-hidden />
          </button>
        );
      })}
    </div>
  );
}
