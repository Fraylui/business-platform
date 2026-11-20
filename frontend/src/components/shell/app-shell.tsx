"use client";

import {
  Bell,
  BookUser,
  ChartColumn,
  ChevronsUpDown,
  CircleUser,
  ClipboardList,
  HandCoins,
  LayoutGrid,
  LogOut,
  Monitor,
  Moon,
  Package,
  PackageCheck,
  ReceiptText,
  Search,
  ShoppingBasket,
  Sun,
  Users,
  Wallet,
  Wrench,
  X,
  type LucideIcon,
} from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { CommandPalette, type Command } from "./command-palette";
import { applyTheme, readTheme, type ThemeChoice } from "./theme";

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

/** Where people go, grouped by the work they do. Optional modules appear only where the business uses them. */
function sectionsFor(commissions: boolean, workOrders: boolean): Section[] {
  return [
    {
      title: "Operación",
      items: [
        { href: "/", label: "Vender", icon: ShoppingBasket, keywords: "mostrador cobrar caja venta nueva" },
        { href: "/ventas", label: "Ventas", icon: ReceiptText, keywords: "dia devoluciones anular tickets" },
        { href: "/caja", label: "Caja", icon: Wallet, keywords: "efectivo abrir cerrar gastos" },
        { href: "/separados", label: "Separados", icon: PackageCheck, keywords: "reservas abonos" },
        ...(workOrders ? [{ href: "/ordenes", label: "Órdenes de trabajo", icon: Wrench, keywords: "taller reparacion presupuesto" }] : []),
      ],
    },
    {
      title: "Catálogo",
      items: [
        { href: "/productos", label: "Productos", icon: Package, keywords: "inventario stock precios lotes" },
        { href: "/compras", label: "Compras", icon: ClipboardList, keywords: "proveedores deudas facturas" },
      ],
    },
    {
      title: "Personas",
      items: [
        { href: "/clientes", label: "Clientes", icon: BookUser, keywords: "fiado deudas cobrar" },
        { href: "/equipo", label: "Equipo", icon: Users, keywords: "trabajadores roles permisos" },
        ...(commissions ? [{ href: "/comisiones", label: "Comisiones", icon: HandCoins, keywords: "pagos personal" }] : []),
      ],
    },
    {
      title: "Análisis",
      items: [{ href: "/reportes", label: "Reportes", icon: ChartColumn, keywords: "ganancia mas vendido excel" }],
    },
  ];
}

const MOBILE_TABS = ["/", "/ventas", "/caja", "/productos"];

/**
 * The frame of every screen: a calm side menu on a computer and a bottom bar on a phone, with search (Ctrl + K), alerts,
 * theme and account always one step away. The content leads; the frame stays quiet.
 */
export function AccessBar() {
  const router = useRouter();
  const pathname = usePathname();
  const { business, businesses, select } = useActiveBusiness();
  const [modules, setModules] = useState({ commissions: false, workOrders: false });
  const [alerts, setAlerts] = useState<{ kind: string; title: string; detail: string; link: string }[]>([]);
  const [palette, setPalette] = useState(false);
  const [more, setMore] = useState(false);
  const [bell, setBell] = useState(false);
  // The frame mounts only after the session loads in the browser, so the saved choice is readable here.
  const [theme, setTheme] = useState<ThemeChoice>(readTheme);

  useEffect(() => {
    if (!business) return;
    let active = true;
    api.capabilities(business.id).then(
      (capabilities) => active && setModules({ commissions: capabilities.enabled.includes("STAFF_COMMISSIONS"), workOrders: capabilities.enabled.includes("WORK_ORDERS") }),
      () => undefined,
    );
    Promise.all([api.access(business.id), api.branches(business.id)])
      .then(([access, branches]) => {
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        const main = allowed.find((branch) => branch.main) ?? allowed[0];
        return main ? api.alerts(business.id, main.id) : null;
      })
      .then((list) => active && list && setAlerts(list.alerts), () => undefined);
    return () => {
      active = false;
    };
  }, [business, pathname]);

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

  const sections = useMemo(() => sectionsFor(modules.commissions, modules.workOrders), [modules]);
  const isCurrent = (href: string) => (href === "/" ? pathname === "/" : pathname.startsWith(href));

  const signOut = useCallback(async () => {
    await api.logout().catch(() => undefined);
    router.replace("/ingresar");
  }, [router]);

  const chooseTheme = (choice: ThemeChoice) => {
    setTheme(choice);
    applyTheme(choice);
  };

  const commands: Command[] = useMemo(
    () => [
      ...sections.flatMap((section) =>
        section.items.map((item) => ({ id: item.href, label: `Ir a ${item.label}`, group: section.title, keywords: item.keywords, icon: item.icon, run: () => router.push(item.href) })),
      ),
      { id: "account", label: "Mi cuenta", group: "Cuenta", keywords: "clave contraseña correo seguridad", icon: CircleUser, run: () => router.push("/cuenta") },
      { id: "theme-light", label: "Usar tema claro", group: "Apariencia", keywords: "luz blanco", icon: Sun, run: () => chooseTheme("light") },
      { id: "theme-dark", label: "Usar tema oscuro", group: "Apariencia", keywords: "noche negro", icon: Moon, run: () => chooseTheme("dark") },
      { id: "theme-system", label: "Tema como el dispositivo", group: "Apariencia", keywords: "automatico sistema", icon: Monitor, run: () => chooseTheme("system") },
      { id: "sign-out", label: "Salir", group: "Cuenta", keywords: "cerrar sesion", icon: LogOut, run: () => void signOut() },
    ],
    [sections, router, signOut],
  );

  return (
    <>
      <aside className="app-sidebar fixed inset-y-0 left-0 z-30 hidden w-60 flex-col border-r border-rule bg-shelf lg:flex" aria-label="Menú">
        <div className="flex items-center gap-2 px-3 pt-3">
          <BusinessSwitcher name={business?.tradeName ?? "Mi negocio"} businesses={businesses} current={business?.id} onSelect={select} />
          <AlertsButton alerts={alerts} open={bell} onToggle={() => setBell((open) => !open)} onClose={() => setBell(false)} align="left" />
        </div>
        <button
          type="button"
          onClick={() => setPalette(true)}
          className="mx-3 mt-3 flex h-9 items-center gap-2 rounded-lg border border-rule bg-shelf-raised px-2.5 text-sm text-ink-soft shadow-lift hover:text-ink"
        >
          <Search className="size-4" aria-hidden />
          <span className="flex-1 text-left">Buscar o ir a…</span>
          <kbd className="rounded border border-rule px-1.5 font-mono text-[11px] text-ink-faint">Ctrl K</kbd>
        </button>
        <nav aria-label="Principal" className="no-scrollbar mt-4 flex-1 space-y-5 overflow-y-auto px-3 pb-4">
          {sections.map((section) => (
            <div key={section.title}>
              <p className="px-2 pb-1 text-xs font-medium text-ink-faint">{section.title}</p>
              <ul className="space-y-0.5">
                {section.items.map((item) => {
                  const active = isCurrent(item.href);
                  const Icon = item.icon;
                  return (
                    <li key={item.href}>
                      <Link
                        href={item.href}
                        aria-current={active ? "page" : undefined}
                        className={`flex h-9 items-center gap-2.5 rounded-lg px-2 text-sm transition-colors ${
                          active ? "bg-shelf-raised font-semibold text-ink shadow-lift" : "text-ink-mid hover:bg-well hover:text-ink"
                        }`}
                      >
                        <Icon className={`size-4 ${active ? "text-sign" : ""}`} aria-hidden />
                        {item.label}
                      </Link>
                    </li>
                  );
                })}
              </ul>
            </div>
          ))}
        </nav>
        <div className="border-t border-rule p-3">
          <ThemeSwitch value={theme} onChange={chooseTheme} />
          <div className="mt-2 flex items-center gap-1">
            <Link href="/cuenta" aria-current={isCurrent("/cuenta") ? "page" : undefined} className="flex h-9 flex-1 items-center gap-2.5 rounded-lg px-2 text-sm text-ink-mid hover:bg-well hover:text-ink">
              <CircleUser className="size-4" aria-hidden />
              Mi cuenta
            </Link>
            <button type="button" onClick={() => void signOut()} className="flex h-9 items-center gap-2 rounded-lg px-2 text-sm text-ink-mid hover:bg-well hover:text-ink">
              <LogOut className="size-4" aria-hidden />
              Salir
            </button>
          </div>
        </div>
      </aside>

      <header className="app-topbar sticky top-0 z-30 flex h-14 items-center gap-2 border-b border-rule bg-counter/90 px-4 backdrop-blur lg:hidden">
        <BusinessSwitcher name={business?.tradeName ?? "Mi negocio"} businesses={businesses} current={business?.id} onSelect={select} />
        <button type="button" aria-label="Buscar" onClick={() => setPalette(true)} className="grid size-10 shrink-0 place-items-center rounded-lg text-ink-mid hover:bg-well">
          <Search className="size-5" aria-hidden />
        </button>
        <AlertsButton alerts={alerts} open={bell} onToggle={() => setBell((open) => !open)} onClose={() => setBell(false)} align="right" />
      </header>

      {pathname !== "/" && (
        <nav aria-label="Accesos rápidos" className="app-bottom-nav fixed inset-x-0 bottom-0 z-30 border-t border-rule bg-counter/95 pb-[env(safe-area-inset-bottom)] backdrop-blur lg:hidden">
          <ul className="grid grid-cols-5">
            {MOBILE_TABS.map((href) => {
              const item = sections.flatMap((section) => section.items).find((entry) => entry.href === href);
              if (!item) return null;
              const Icon = item.icon;
              const active = isCurrent(href);
              return (
                <li key={href}>
                  <Link href={href} aria-current={active ? "page" : undefined} className={`flex h-16 flex-col items-center justify-center gap-1 text-[11px] font-medium ${active ? "text-sign" : "text-ink-soft"}`}>
                    <Icon className="size-5" aria-hidden />
                    {item.label}
                  </Link>
                </li>
              );
            })}
            <li>
              <button type="button" onClick={() => setMore(true)} className="flex h-16 w-full flex-col items-center justify-center gap-1 text-[11px] font-medium text-ink-soft">
                <LayoutGrid className="size-5" aria-hidden />
                Más
              </button>
            </li>
          </ul>
        </nav>
      )}
      {pathname === "/" && (
        <button type="button" onClick={() => setMore(true)} className="sr-only focus:not-sr-only lg:hidden">
          Más
        </button>
      )}

      {more && (
        <div className="fixed inset-0 z-50 lg:hidden" role="dialog" aria-modal="true" aria-label="Todo el menú">
          <button type="button" aria-label="Cerrar menú" className="absolute inset-0 bg-scrim" onClick={() => setMore(false)} />
          <div className="absolute inset-x-0 bottom-0 max-h-[85dvh] overflow-y-auto rounded-t-2xl bg-shelf-raised p-4 pb-[max(1rem,env(safe-area-inset-bottom))] shadow-float">
            <div className="mb-2 flex items-center justify-between">
              <p className="font-semibold">Todo</p>
              <button type="button" aria-label="Cerrar" onClick={() => setMore(false)} className="grid size-10 place-items-center rounded-lg hover:bg-well">
                <X className="size-5" aria-hidden />
              </button>
            </div>
            {sections.map((section) => (
              <div key={section.title} className="mt-3">
                <p className="pb-1 text-xs font-medium text-ink-faint">{section.title}</p>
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
                <Link href="/cuenta" onClick={() => setMore(false)} className="flex h-12 items-center justify-center gap-2 rounded-xl border border-rule font-medium">
                  <CircleUser className="size-4" aria-hidden />
                  Mi cuenta
                </Link>
                <button type="button" onClick={() => void signOut()} className="flex h-12 items-center justify-center gap-2 rounded-xl border border-rule font-medium">
                  <LogOut className="size-4" aria-hidden />
                  Salir
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      <CommandPalette open={palette} onClose={() => setPalette(false)} commands={commands} />
    </>
  );
}

function BusinessSwitcher(props: { name: string; businesses: { id: string; tradeName: string }[]; current?: string; onSelect: (id: string) => void }) {
  const { name, businesses, current, onSelect } = props;
  const initials = name
    .split(/\s+/)
    .slice(0, 2)
    .map((word) => word[0] ?? "")
    .join("")
    .toUpperCase();
  return (
    <div className="relative flex min-w-0 flex-1 items-center gap-2 rounded-lg px-1.5 py-1 hover:bg-well">
      <span aria-hidden className="grid size-7 shrink-0 place-items-center rounded-md bg-sign text-xs font-semibold text-on-sign">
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
          <ChevronsUpDown className="pointer-events-none absolute right-1.5 size-4 text-ink-faint" aria-hidden />
        </>
      )}
    </div>
  );
}

function AlertsButton(props: {
  alerts: { kind: string; title: string; detail: string; link: string }[];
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
      if (event instanceof KeyboardEvent ? event.key === "Escape" : !box.current?.contains(event.target as Node)) onClose();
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
          <span className="absolute top-1 right-1 grid min-w-4 place-items-center rounded-full bg-sign px-1 text-[10px] leading-4 font-semibold text-on-sign tabular">{alerts.length}</span>
        )}
      </button>
      {open && (
        <div className={`absolute top-full z-50 mt-2 w-80 max-w-[calc(100vw-2rem)] overflow-hidden rounded-xl bg-shelf-raised shadow-float ${align === "left" ? "left-0" : "right-0"}`}>
          <p className="border-b border-rule px-4 py-3 text-sm font-semibold">Avisos</p>
          {alerts.length === 0 ? (
            <p className="px-4 py-6 text-center text-sm text-ink-soft">Todo en orden. No hay nada pendiente.</p>
          ) : (
            <ul className="max-h-96 divide-y divide-rule overflow-y-auto">
              {alerts.map((alert) => (
                <li key={alert.kind}>
                  <Link href={alert.link} onClick={onClose} className="block px-4 py-3 hover:bg-shelf">
                    <span className="block text-sm font-medium">{alert.title}</span>
                    {alert.detail && <span className="mt-0.5 block truncate text-xs text-ink-soft">{alert.detail}</span>}
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  );
}

function ThemeSwitch({ value, onChange }: { value: ThemeChoice; onChange: (choice: ThemeChoice) => void }) {
  const options: { value: ThemeChoice; label: string; icon: LucideIcon }[] = [
    { value: "light", label: "Claro", icon: Sun },
    { value: "dark", label: "Oscuro", icon: Moon },
    { value: "system", label: "Automático", icon: Monitor },
  ];
  return (
    <div role="radiogroup" aria-label="Tema" className="grid grid-cols-3 gap-0.5 rounded-lg bg-well p-0.5">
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
            className={`grid h-7 place-items-center rounded-md transition-colors ${selected ? "bg-shelf-raised text-ink shadow-lift" : "text-ink-soft hover:text-ink"}`}
          >
            <Icon className="size-3.5" aria-hidden />
          </button>
        );
      })}
    </div>
  );
}
