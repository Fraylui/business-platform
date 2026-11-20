"use client";

import { LoaderCircle, PackagePlus, Search, SlidersHorizontal } from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { Sheet } from "@/components/sheet";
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
  const [notice, setNotice] = useState<string | null>(null);
  const searchTimer = useRef<number | undefined>(undefined);

  const listKey = `${search}|${attention}|${revision}`;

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
    api.products(businessId, { search, attention }).then(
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
  }, [businessId, search, attention, listKey]);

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
      const next = await api.products(businessId, { search, attention, cursor: result.page.nextCursor });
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
  const filters: { value: ProductAttention; label: string; count: number | undefined; tone: string }[] = [
    { value: "ALL", label: "Productos", count: summary?.products, tone: "" },
    { value: "LOW_STOCK", label: "Se acaban", count: summary?.lowStock, tone: summary?.lowStock ? "text-warn" : "" },
    { value: "EXPIRING", label: "Por vencer", count: summary?.expiring, tone: summary?.expiring ? "text-danger" : "" },
  ];
  const nothingYet = shown?.items.length === 0 && !search && attention === "ALL";

  return (
    <main className="mx-auto w-full max-w-5xl px-4 py-6 sm:px-10 sm:py-10">
      <div className="flex items-end justify-between gap-3">
        <div className="min-w-0">
          <div>
          <p className="font-mono text-[11px] tracking-[0.12em] text-ink-faint uppercase">Catálogo</p>
          <h1 className="mt-1 font-display text-[1.75rem] leading-tight font-semibold whitespace-nowrap sm:text-[2rem]">Tu estante</h1>
        </div>
          {summary?.stockValueCents != null && summary.stockValueCents > 0 && (
            <p className="mt-1 text-ink-mid">
              Mercadería a costo: <strong className="tabular">{formatMoney(summary.stockValueCents)}</strong>
            </p>
          )}
        </div>
        {can("BUSINESS_CONFIGURE") && (
          <button
            type="button"
            onClick={() => setSettingsOpen(true)}
            aria-label="Funciones de productos"
            className="grid size-12 shrink-0 place-items-center rounded-xl border border-rule-strong hover:border-ink"
          >
            <SlidersHorizontal className="size-5" aria-hidden />
          </button>
        )}
      </div>

      <div role="group" aria-label="Filtrar productos" className="mt-4 grid grid-cols-3 border-y border-rule">
        {filters.map((filter) => (
          <button
            key={filter.value}
            type="button"
            aria-pressed={attention === filter.value}
            onClick={() => setAttention(filter.value)}
            className={`relative min-w-0 border-rule px-2 py-2.5 text-left transition-colors not-first:border-l hover:bg-shelf ${attention === filter.value ? "bg-shelf-raised" : ""}`}
          >
            <span className={`block font-display text-4xl leading-none font-semibold tabular ${filter.tone}`}>{filter.count ?? "–"}</span>
            <span className="block truncate text-sm font-semibold text-ink-mid">{filter.label}</span>
            {attention === filter.value && <span className="absolute inset-x-0 -bottom-0.5 h-1 bg-sign" aria-hidden />}
          </button>
        ))}
      </div>

      {pendingGroups.length > 0 && (
        <button
          type="button"
          onClick={() => setPendingOpen(true)}
          className="mt-3 flex min-h-14 w-full items-center justify-between gap-3 rounded-xl bg-warn-wash px-4 py-2 text-left"
        >
          <span>
            <span className="block font-bold text-warn">
              {pendingGroups.length} {pendingGroups.length === 1 ? "producto vendido" : "productos vendidos"} sin registrar
            </span>
            <span className="block text-sm text-ink-mid">Regístralos para controlar su stock y su ganancia.</span>
          </span>
          <span className="shrink-0 font-bold underline underline-offset-4">Revisar</span>
        </button>
      )}

      <div className="sticky top-0 z-10 -mx-4 mt-3 flex gap-2 bg-counter/95 px-4 py-2 backdrop-blur-sm sm:-mx-6 sm:px-6">
        <div className="relative min-w-0 flex-1">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-5 -translate-y-1/2 text-ink-soft" aria-hidden />
          <input
            type="search"
            value={typed}
            onChange={(event) => typeSearch(event.target.value)}
            aria-label="Buscar por nombre, marca o código de barras"
            placeholder="Buscar producto"
            className="h-12 w-full rounded-xl border border-rule-strong bg-shelf-raised pr-3 pl-10 text-base outline-none focus:border-ink"
          />
        </div>
        {can("PRODUCT_MANAGE") && (
          <button
            type="button"
            onClick={() => setForm({ product: null })}
            className="inline-flex h-12 shrink-0 items-center gap-2 rounded-xl bg-sign px-4 font-bold text-on-sign transition-colors hover:bg-sign-pressed"
          >
            <PackagePlus className="size-5" aria-hidden />
            Agregar
          </button>
        )}
      </div>

      {listFailure && (
        <div role="alert" className="mt-3 rounded-xl bg-danger/10 p-4">
          <p className="font-semibold text-danger">{listFailure}</p>
          <button type="button" onClick={() => refresh()} className="mt-1 h-11 font-bold underline underline-offset-4">
            Reintentar
          </button>
        </div>
      )}

      {!shown && !listFailure && <LoaderCircle className="mx-auto mt-10 size-7 animate-spin text-ink-soft" aria-label="Cargando" />}

      {nothingYet && (
        <div className="mx-auto mt-10 max-w-sm text-center">
          <p className="font-display text-2xl font-semibold tracking-tight">Tu estante está vacío</p>
          <p className="mt-1 text-ink-mid">Agrega lo que más vendes. Con unos pocos productos ya puedes empezar.</p>
        </div>
      )}

      {shown && shown.items.length === 0 && !nothingYet && <p className="mt-8 text-center text-ink-mid">No encontramos productos con ese filtro.</p>}

      {shown && shown.items.length > 0 && (
        <ul className="mt-1 divide-y divide-rule">
          {shown.items.map((product) => (
            <ProductRow key={product.id} product={product} onOpen={() => setViewingId(product.id)} />
          ))}
        </ul>
      )}

      {shown?.nextCursor && (
        <button type="button" disabled={loadingMore} onClick={() => void loadMore()} className="mt-3 h-12 w-full rounded-xl border border-rule-strong font-semibold">
          {loadingMore ? "Cargando" : "Ver más productos"}
        </button>
      )}

      {notice && (
        <p role="status" className="fixed inset-x-4 bottom-5 z-50 mx-auto max-w-sm rounded-xl bg-ink px-4 py-3 text-center font-semibold text-counter shadow-float">
          {notice}
        </p>
      )}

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
    </main>
  );
}

function ProductRow({ product, onOpen }: { product: ProductSummary; onOpen: () => void }) {
  const service = product.kind === "SERVICE";
  const out = !service && product.stock === 0;
  return (
    <li>
      <button type="button" onClick={onOpen} className="grid min-h-18 w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 py-2.5 text-left transition-colors hover:bg-shelf sm:px-2">
        <span className="min-w-0">
          <span className="block font-semibold break-words">{product.name}</span>
          <span className="block truncate text-sm text-ink-soft">{[product.brand, product.lineName].filter(Boolean).join(" · ") || product.presentationName}</span>
          {product.expiringSoon && product.nearestExpiry && (
            <span className="mt-0.5 inline-block rounded bg-warn-wash px-1.5 py-0.5 text-xs font-bold text-warn">Vence {formatDate(product.nearestExpiry)}</span>
          )}
        </span>
        <span className="text-right">
          <span className="block font-display text-3xl leading-none font-semibold tabular">{formatMoney(product.priceCents)}</span>
          <span className={`mt-0.5 block text-sm font-semibold tabular ${out ? "text-danger" : product.lowStock ? "text-warn" : "text-ink-soft"}`}>
            {service ? "Servicio" : out ? "Sin stock" : formatStock(product.stock, product.unit)}
          </span>
        </span>
      </button>
    </li>
  );
}
