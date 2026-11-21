"use client";

import { Empty, Loading, Notice, Page, PageHeader, Toolbar } from "@/components/ui/page";
import { ClipboardCheck, FileSpreadsheet, Percent, PackagePlus, Search, SlidersHorizontal } from "lucide-react";
import Link from "next/link";
import { TABLE_WIDTH, useMedia } from "@/components/ui/media";
import { FilterChips, PlainHeader, SortHeader, SortMenu } from "@/components/ui/table";
import { useEffect, useMemo, useRef, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { Sheet } from "@/components/sheet";
import { ProductImport } from "./product-import";
import { formatDate, formatStock } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import {
  api,
  errorMessage,
  type Branch,
  type BusinessCapability,
  type InventorySummary,
  type MyAccess,
  type Permission,
  type ProductAttention,
  type ProductDetail,
  type ProductPage,
  type ProductSort,
  type ProductSummary,
  type UnregisteredItem,
} from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { InventorySettings } from "./inventory-settings";
import { PendingRegistration } from "./pending-registration";
import { groupUnregistered, type UnregisteredGroup } from "@/domain/unregistered";
import { ProductCard } from "./product-card";
import { ProductForm } from "./product-form";
import { StockForm } from "./stock-form";

interface Workshop {
  access: MyAccess;
  branches: Branch[];
  capabilities: BusinessCapability[];
  lines: string[];
  summary: InventorySummary;
}

export function ProductsScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <ProductsWorkspace key={business.id} businessId={business.id} />}
    </div>
  );
}

function ProductsWorkspace({ businessId }: { businessId: string }) {
  const [workshop, setWorkshop] = useState<Workshop | null>(null);
  const [typed, setTyped] = useState("");
  const [search, setSearch] = useState("");
  const [attention, setAttention] = useState<ProductAttention>("ALL");
  const [sort, setSort] = useState<ProductSort>("NAME");
  const [revision, setRevision] = useState(0);
  const [result, setResult] = useState<{ key: string; page: ProductPage } | null>(null);
  const [failure, setFailure] = useState<{ key: string; message: string } | null>(null);
  const [loadingMore, setLoadingMore] = useState(false);
  const [viewingId, setViewingId] = useState<string | null>(null);
  const [form, setForm] = useState<{ product: ProductDetail | null; registering?: UnregisteredGroup } | null>(null);
  const [unregistered, setUnregistered] = useState<UnregisteredItem[]>([]);
  const [pendingOpen, setPendingOpen] = useState(false);
  const [moving, setMoving] = useState<ProductDetail | null>(null);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [importing, setImporting] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const searchTimer = useRef<number | undefined>(undefined);

  const listKey = `${search}|${attention}|${sort}|${revision}`;
  const searchBox = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement;
      if (event.key !== "/" || event.ctrlKey || event.metaKey || target.closest("input, textarea, select, [contenteditable]")) return;
      event.preventDefault();
      searchBox.current?.focus();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  useEffect(() => {
    let active = true;
    Promise.all([
      api.access(businessId),
      api.branches(businessId),
      api.capabilities(businessId),
      api.productLines(businessId),
      api.inventorySummary(businessId),
    ]).then(
      ([access, branches, capabilities, lines, summary]) => {
        if (active) setWorkshop({ access, branches, capabilities: capabilities.enabled, lines, summary });
      },
      (reason: unknown) => {
        if (active) setFailure({ key: "workshop", message: errorMessage(reason) });
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, revision]);

  useEffect(() => {
    let active = true;
    api.products(businessId, { search, attention, sort }).then(
      (page) => {
        if (active) setResult({ key: listKey, page });
      },
      (reason: unknown) => {
        if (active) setFailure({ key: listKey, message: errorMessage(reason) });
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, search, attention, sort, listKey]);

  useEffect(() => {
    if (!notice) return;
    const timer = window.setTimeout(() => setNotice(null), 2800);
    return () => window.clearTimeout(timer);
  }, [notice]);

  const can = (permission: Permission) => Boolean(workshop && (workshop.access.owner || permission in workshop.access.permissions));
  const stockBranches = useMemo(() => {
    if (!workshop) return [];
    return workshop.access.allBranches ? workshop.branches : workshop.branches.filter((branch) => workshop.access.branchIds.includes(branch.id));
  }, [workshop]);

  const canRegisterPending = can("PRODUCT_MANAGE");
  useEffect(() => {
    if (!canRegisterPending || stockBranches.length === 0) return;
    let active = true;
    Promise.all(stockBranches.map((branch) => api.unregisteredItems(businessId, branch.id))).then(
      (lists) => {
        if (active) setUnregistered(lists.flat());
      },
      () => undefined,
    );
    return () => {
      active = false;
    };
  }, [businessId, canRegisterPending, stockBranches, revision]);
  const pendingGroups = useMemo(() => groupUnregistered(unregistered), [unregistered]);

  const resolveGroup = async (group: UnregisteredGroup, productId: string | null) => {
    await Promise.all(group.lineIds.map((lineId) => api.resolveUnregistered(businessId, lineId, productId).catch(() => undefined)));
  };

  const refresh = (message?: string) => {
    setRevision((value) => value + 1);
    if (message) setNotice(message);
  };

  const typeSearch = (value: string) => {
    setTyped(value);
    window.clearTimeout(searchTimer.current);
    searchTimer.current = window.setTimeout(() => setSearch(value.trim()), 220);
  };

  const loadMore = async () => {
    if (!result?.page.nextCursor) return;
    setLoadingMore(true);
    try {
      const next = await api.products(businessId, { search, attention, sort, cursor: result.page.nextCursor });
      setResult({ key: result.key, page: { items: [...result.page.items, ...next.items], nextCursor: next.nextCursor } });
    } catch (reason) {
      setFailure({ key: listKey, message: errorMessage(reason) });
    } finally {
      setLoadingMore(false);
    }
  };

  const shown = result?.key === listKey ? result.page : null;
  const listFailure = failure?.key === listKey || failure?.key === "workshop" ? failure.message : null;
  const summary = workshop?.summary;
  const canMoveStock = can("STOCK_ADJUST") || can("PURCHASE_REGISTER");
  const filters = [
    { value: "ALL" as const, label: "Productos", count: summary?.products },
    { value: "LOW_STOCK" as const, label: "Se acaban", count: summary?.lowStock, tone: summary?.lowStock ? "text-warn" : undefined },
    { value: "EXPIRING" as const, label: "Por vencer", count: summary?.expiring, tone: summary?.expiring ? "text-danger" : undefined },
  ];
  const nothingYet = shown?.items.length === 0 && !search && attention === "ALL";

  return (
    <Page>
      <PageHeader
        area="Catálogo"
        title="Tu estante"
        lead={
          summary?.stockValueCents != null && summary.stockValueCents > 0 ? (
            <>
              Mercadería a costo: <strong className="font-semibold text-ink tabular">{formatMoney(summary.stockValueCents)}</strong>
            </>
          ) : undefined
        }
      >
        {can("COST_VIEW") && (
          <Link
            href="/productos/margenes"
            className="inline-flex h-10 items-center gap-2 rounded-lg border border-rule bg-shelf-raised px-3 text-sm font-medium transition-colors hover:border-rule-strong"
          >
            <Percent className="size-4" aria-hidden />
            Márgenes
          </Link>
        )}
        {(can("STOCK_ADJUST") || can("SALES_SELL")) && (
          <Link
            href="/productos/conteo"
            className="inline-flex h-10 items-center gap-2 rounded-lg border border-rule bg-shelf-raised px-3 text-sm font-medium transition-colors hover:border-rule-strong"
          >
            <ClipboardCheck className="size-4" aria-hidden />
            Contar la tienda
          </Link>
        )}
        {can("BUSINESS_CONFIGURE") && (
          <button
            type="button"
            onClick={() => setSettingsOpen(true)}
            className="inline-flex h-10 items-center gap-2 rounded-lg border border-rule bg-shelf-raised px-3 text-sm font-medium transition-colors hover:border-rule-strong"
          >
            <SlidersHorizontal className="size-4" aria-hidden />
            Funciones
          </button>
        )}
      </PageHeader>

      {pendingGroups.length > 0 && (
        <button
          type="button"
          onClick={() => setPendingOpen(true)}
          className="mt-3 flex min-h-14 w-full items-center justify-between gap-3 rounded-xl bg-warn-wash px-4 py-2 text-left"
        >
          <span>
            <span className="block font-semibold text-warn">
              {pendingGroups.length} {pendingGroups.length === 1 ? "producto vendido" : "productos vendidos"} sin registrar
            </span>
            <span className="block text-sm text-ink-mid">Regístralos para controlar su stock y su ganancia.</span>
          </span>
          <span className="shrink-0 font-semibold underline underline-offset-4">Revisar</span>
        </button>
      )}

      <Toolbar className="space-y-2.5">
        <div className="flex gap-2">
        <div className="relative min-w-0 flex-1">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-faint" aria-hidden />
          <input
            ref={searchBox}
            type="search"
            value={typed}
            onChange={(event) => typeSearch(event.target.value)}
            aria-label="Buscar por nombre, marca o código de barras"
            placeholder="Buscar producto o código"
            className="h-10 w-full rounded-lg border border-rule bg-shelf-raised pr-10 pl-9 text-[15px] outline-none placeholder:text-ink-faint focus:border-ink-soft"
          />
          <kbd className="pointer-events-none absolute top-1/2 right-2.5 hidden -translate-y-1/2 rounded border border-rule px-1.5 font-mono text-[11px] text-ink-faint sm:block">/</kbd>
        </div>
        {can("PRODUCT_MANAGE") && (
          <button
            type="button"
            onClick={() => setImporting(true)}
            className="inline-flex h-10 shrink-0 items-center gap-2 rounded-lg border border-rule bg-shelf-raised px-3 text-sm font-medium transition-colors hover:border-rule-strong"
          >
            <FileSpreadsheet className="size-4" aria-hidden />
            <span className="hidden sm:inline">Desde Excel</span>
            <span className="sr-only sm:hidden">Importar desde Excel</span>
          </button>
        )}
        {can("PRODUCT_MANAGE") && (
          <button
            type="button"
            onClick={() => setForm({ product: null })}
            className="inline-flex h-10 shrink-0 items-center gap-2 rounded-lg bg-sign px-4 text-sm font-semibold text-on-sign transition-colors hover:bg-sign-pressed"
          >
            <PackagePlus className="size-4" aria-hidden />
            Agregar
          </button>
        )}
        </div>
        <div className="flex items-center justify-between gap-2">
          <FilterChips label="Filtrar productos" chips={filters} value={attention} onChange={setAttention} />
          <SortMenu options={SORTS} value={sort} onChange={setSort} />
        </div>
      </Toolbar>

      {listFailure && (
        <div role="alert" className="mt-3 rounded-xl bg-danger/10 p-4">
          <p className="font-semibold text-danger">{listFailure}</p>
          <button type="button" onClick={() => refresh()} className="mt-1 h-11 font-semibold underline underline-offset-4">
            Reintentar
          </button>
        </div>
      )}

      {!shown && !listFailure && <Loading shape="list" />}

      {nothingYet && (
        <Empty title="Tu estante está vacío" detail="Agrega lo que más vendes; con unos pocos productos ya puedes empezar.">
          {can("PRODUCT_MANAGE") && (
            <>
              <button
                type="button"
                onClick={() => setImporting(true)}
                className="inline-flex h-10 items-center gap-2 rounded-lg bg-ink px-3 text-sm font-semibold text-counter transition-colors hover:bg-ink/90"
              >
                <FileSpreadsheet className="size-4" aria-hidden />
                Cargar desde Excel
              </button>
              <button
                type="button"
                onClick={() => setForm({ product: null })}
                className="inline-flex h-10 items-center gap-2 rounded-lg border border-rule px-3 text-sm font-medium transition-colors hover:border-rule-strong"
              >
                Agregar uno por uno
              </button>
            </>
          )}
        </Empty>
      )}

      {shown && shown.items.length === 0 && !nothingYet && <Empty title="Nada con ese filtro" detail="Prueba con otro nombre o código, o quita el filtro." />}

      {shown && shown.items.length > 0 && (
        <ProductList products={shown.items} sort={sort} onSort={setSort} onOpen={setViewingId} showValue={can("COST_VIEW")} />
      )}

      {shown?.nextCursor && (
        <button type="button" disabled={loadingMore} onClick={() => void loadMore()} className="mt-3 h-12 w-full rounded-xl border border-rule-strong font-semibold">
          {loadingMore ? "Cargando" : "Ver más productos"}
        </button>
      )}

      <Notice message={notice} />

      <Sheet open={viewingId !== null && !form && !moving} title="Producto" onClose={() => setViewingId(null)}>
        {viewingId && workshop && (
          <ProductCard
            businessId={businessId}
            productId={viewingId}
            revision={revision}
            expiryAlertDays={workshop.summary.expiryAlertDays}
            canManage={can("PRODUCT_MANAGE")}
            canMoveStock={canMoveStock}
            commissions={
              workshop.capabilities.includes("STAFF_COMMISSIONS") && (can("COMMISSION_VIEW") || can("COMMISSION_MANAGE"))
                ? { canManage: can("COMMISSION_MANAGE") }
                : undefined
            }
            onEdit={(product) => setForm({ product })}
            onMove={setMoving}
            onChanged={() => {
              setViewingId(null);
              refresh("Producto actualizado");
            }}
          />
        )}
      </Sheet>

      <Sheet open={pendingOpen && !form} title="Por registrar" onClose={() => setPendingOpen(false)}>
        {pendingOpen && (
          <PendingRegistration
            groups={pendingGroups}
            onRegister={(group) => setForm({ product: null, registering: group })}
            onDismiss={async (group) => {
              await resolveGroup(group, null);
              refresh("Quitado de la lista");
            }}
          />
        )}
      </Sheet>

      <Sheet open={form !== null} title={form?.product ? "Editar producto" : "Nuevo producto"} onClose={() => setForm(null)}>
        {form && workshop && (
          <ProductForm
            businessId={businessId}
            product={form.product}
            capabilities={workshop.capabilities}
            lines={workshop.lines}
            canSetOpeningStock={can("STOCK_ADJUST")}
            canSeeCosts={can("COST_VIEW")}
            branchId={stockBranches[0]?.id ?? null}
            start={form.registering ? { name: form.registering.name, priceCents: form.registering.lastPriceCents } : undefined}
            onSaved={async (productId) => {
              const registering = form.registering;
              setForm(null);
              if (registering) {
                await resolveGroup(registering, productId);
              } else {
                setViewingId(productId);
              }
              refresh(registering ? "Producto registrado" : "Producto guardado");
            }}
          />
        )}
      </Sheet>

      <Sheet open={moving !== null} title="Entrada o salida" onClose={() => setMoving(null)}>
        {moving && (
          <StockForm
            businessId={businessId}
            product={moving}
            branches={stockBranches}
            canPurchase={can("PURCHASE_REGISTER")}
            canAdjust={can("STOCK_ADJUST")}
            canSeeCosts={can("COST_VIEW")}
            onSaved={() => {
              setMoving(null);
              refresh("Movimiento registrado");
            }}
          />
        )}
      </Sheet>

      <Sheet open={importing} title="Importar desde Excel" onClose={() => setImporting(false)}>
        {importing && (
          <ProductImport
            businessId={businessId}
            branchId={(stockBranches.find((branch) => branch.main) ?? stockBranches[0])?.id ?? null}
            onDone={(created) => {
              setImporting(false);
              refresh(created === 1 ? "1 producto importado" : `${created} productos importados`);
            }}
          />
        )}
      </Sheet>

      <Sheet open={settingsOpen} title="Funciones" onClose={() => setSettingsOpen(false)}>
        {settingsOpen && workshop && (
          <InventorySettings
            businessId={businessId}
            capabilities={workshop.capabilities}
            expiryAlertDays={workshop.summary.expiryAlertDays}
            onSaved={() => {
              setSettingsOpen(false);
              refresh("Funciones guardadas");
            }}
          />
        )}
      </Sheet>
    </Page>
  );
}

const SORTS: { value: ProductSort; label: string }[] = [
  { value: "NAME", label: "Nombre, de la A a la Z" },
  { value: "PRICE_HIGH", label: "Precio, mayor primero" },
  { value: "PRICE_LOW", label: "Precio, menor primero" },
  { value: "STOCK_LOW", label: "Lo que se acaba primero" },
  { value: "STOCK_HIGH", label: "Lo que más hay primero" },
];

/** Stock in words and in tone: what is out, what is running low, and services that have none. */
function StockText({ product }: { product: ProductSummary }) {
  if (product.kind === "SERVICE") return <span className="text-ink-soft">Servicio</span>;
  if (product.stock === 0) return <span className="font-medium text-danger">Sin stock</span>;
  return <span className={product.lowStock ? "font-medium text-warn" : "text-ink-mid"}>{formatStock(product.stock, product.unit)}</span>;
}

function Expiry({ product }: { product: ProductSummary }) {
  if (!product.expiringSoon || !product.nearestExpiry) return null;
  return <span className="ml-2 inline-block rounded bg-warn-wash px-1.5 py-0.5 align-middle text-[11px] font-medium text-warn">Vence {formatDate(product.nearestExpiry)}</span>;
}

/**
 * The shelf as a table on a computer, where every column title sorts it, and as a compact list on a phone, where the
 * sort menu above does the same. The server sorts, so every page keeps the order.
 */
function ProductList({
  products,
  sort,
  onSort,
  onOpen,
  showValue,
}: {
  products: ProductSummary[];
  sort: ProductSort;
  onSort: (sort: ProductSort) => void;
  onOpen: (id: string) => void;
  showValue: boolean;
}) {
  const wide = useMedia(TABLE_WIDTH);
  if (!wide) {
    return (
      <ul className="divide-y divide-rule-soft">
        {products.map((product) => (
          <li key={product.id}>
            <button type="button" onClick={() => onOpen(product.id)} className="grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 py-3 text-left">
              <span className="min-w-0">
                <span className="block font-medium break-words">{product.name}</span>
                <span className="block truncate text-[13px] text-ink-soft">{[product.brand, product.lineName].filter(Boolean).join(" · ") || product.presentationName}</span>
                <Expiry product={product} />
              </span>
              <span className="text-right">
                <span className="block font-mono text-[15px] font-semibold tabular">{formatMoney(product.priceCents)}</span>
                <span className="block text-[13px] tabular">
                  <StockText product={product} />
                </span>
              </span>
            </button>
          </li>
        ))}
      </ul>
    );
  }
  const price = sort === "PRICE_HIGH" || sort === "PRICE_LOW";
  const stock = sort === "STOCK_LOW" || sort === "STOCK_HIGH";
  // A column where every row says the same thing is noise: it only appears when products are sold in different ways.
  const presentations = products.some((product) => product.presentationName !== "Unidad");
  return (
    <table className="w-full text-sm">
      <caption className="sr-only">Productos del estante</caption>
      <thead className="border-b border-rule">
        <tr>
          <SortHeader label="Producto" active={sort === "NAME"} direction="ascending" onSort={() => onSort("NAME")} />
          {presentations && <PlainHeader>Se vende por</PlainHeader>}
          <SortHeader label="Precio" align="right" active={price} direction={sort === "PRICE_LOW" ? "ascending" : "descending"} onSort={() => onSort(sort === "PRICE_HIGH" ? "PRICE_LOW" : "PRICE_HIGH")} />
          <SortHeader label="Stock" align="right" active={stock} direction={sort === "STOCK_HIGH" ? "descending" : "ascending"} onSort={() => onSort(sort === "STOCK_LOW" ? "STOCK_HIGH" : "STOCK_LOW")} />
          {showValue && <PlainHeader align="right">A costo</PlainHeader>}
        </tr>
      </thead>
      <tbody>
        {products.map((product) => (
          <tr key={product.id} onClick={() => onOpen(product.id)} className="cursor-pointer border-b border-rule-soft transition-colors hover:bg-shelf">
            <td className="max-w-0 px-3 py-2.5">
              <button type="button" onClick={(event) => (event.stopPropagation(), onOpen(product.id))} className="block w-full truncate text-left font-medium outline-offset-2">
                {product.name}
                <Expiry product={product} />
              </button>
              {(product.brand || product.lineName) && <span className="block truncate text-[13px] text-ink-soft">{[product.brand, product.lineName].filter(Boolean).join(" · ")}</span>}
            </td>
            {presentations && <td className="px-3 py-2.5 text-ink-mid">{product.presentationName}</td>}
            <td className="px-3 py-2.5 text-right font-mono font-semibold tabular">{formatMoney(product.priceCents)}</td>
            <td className="px-3 py-2.5 text-right tabular">
              <StockText product={product} />
            </td>
            {showValue && <td className="px-3 py-2.5 text-right font-mono text-ink-mid tabular">{product.stockValueCents != null ? formatMoney(product.stockValueCents) : "—"}</td>}
          </tr>
        ))}
      </tbody>
    </table>
  );
}
