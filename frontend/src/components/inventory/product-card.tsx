"use client";

import { RecordFields } from "@/components/fields/record-fields";
import { Loading } from "@/components/ui/page";
import { CommissionRules } from "@/components/commissions/commission-rules";
import { Archive, ArchiveRestore, ArrowLeftRight, Pencil, Tag } from "lucide-react";
import { useEffect, useState } from "react";
import { expiryState, formatDate, formatStock, todayInPeru, unitLabels } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import { api, errorMessage, type Branch, type MovementPage, type MovementView, type ProductDetail } from "@/lib/api";
import { AlternativesEditor } from "./alternatives-editor";
import { ComboEditor } from "./combo-editor";
import { RecipeEditor } from "./recipe-editor";
import { PriceTiers } from "./price-tiers";
import { ProductTaxEditor } from "./product-tax-editor";
import { FormProblem } from "./controls";
import { StockGrid } from "./stock-grid";

const MOVEMENT_LABELS: Record<MovementView["type"], string> = {
  OPENING: "Inventario inicial",
  PURCHASE: "Compra",
  ADJUSTMENT_IN: "Sobrante",
  ADJUSTMENT_OUT: "Faltante",
  LOSS: "Merma o daño",
  EXPIRED: "Vencido",
  INTERNAL_USE: "Consumo interno",
  COUNT_GAIN: "Conteo: sobró",
  COUNT_LOSS: "Conteo: faltó",
  SALE: "Venta",
  RETURN: "Devolución",
  LAYAWAY: "Separado",
  LAYAWAY_RELEASE: "Vuelve de un separado",
  TRANSFER_OUT: "Traspaso enviado",
  TRANSFER_IN: "Traspaso recibido",
  TRANSFER_LOSS: "No llegó en el traspaso",
};

const dateTime = new Intl.DateTimeFormat("es-PE", { dateStyle: "medium", timeStyle: "short", timeZone: "America/Lima" });

interface ProductCardProps {
  businessId: string;
  productId: string;
  revision: number;
  expiryAlertDays: number;
  canManage: boolean;
  canMoveStock: boolean;
  /** Present only where the business uses commissions and the person may see them. */
  commissions?: { canManage: boolean };
  onEdit: (product: ProductDetail) => void;
  onMove: (product: ProductDetail) => void;
  onChanged: () => void;
}

/** The full story of one product: what it is, what remains and everything that happened to it. */
export function ProductCard({ businessId, productId, revision, expiryAlertDays, canManage, canMoveStock, commissions, onEdit, onMove, onChanged }: ProductCardProps) {
  const [loaded, setLoaded] = useState<{ key: string; product: ProductDetail; movements: MovementPage } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [confirming, setConfirming] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [today] = useState(todayInPeru);
  /** The branches this person sees; the selector appears with two or more. */
  const [branches, setBranches] = useState<Branch[]>([]);
  const [branchId, setBranchId] = useState<string | null>(null);
  const key = `${productId}:${revision}:${branchId ?? "all"}`;

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId)]).then(
      ([access, all]) => active && setBranches(all.filter((branch) => access.owner || access.allBranches || access.branchIds.includes(branch.id))),
      () => undefined,
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  useEffect(() => {
    let active = true;
    Promise.all([api.product(businessId, productId, branchId), api.productMovements(businessId, productId)]).then(
      ([product, movements]) => {
        if (active) setLoaded({ key, product, movements });
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, productId, branchId, key]);

  if (failure) return <div className="p-5"><FormProblem message={failure} /></div>;
  if (!loaded || loaded.key !== key) return <div className="p-6"><Loading shape="block" /></div>;

  const { product, movements } = loaded;
  const isService = product.kind === "SERVICE";
  const archived = product.status === "ARCHIVED";
  const low = !isService && product.minimumStock > 0 && product.stock <= product.minimumStock;

  const changeStatus = async () => {
    setProblem(null);
    try {
      if (archived) await api.restoreProduct(businessId, product.id);
      else await api.archiveProduct(businessId, product.id);
      onChanged();
    } catch (reason) {
      setProblem(errorMessage(reason));
      setConfirming(false);
    }
  };

  const loadMore = async () => {
    if (!movements.nextCursor) return;
    setLoadingMore(true);
    try {
      const next = await api.productMovements(businessId, product.id, movements.nextCursor);
      setLoaded({ key, product, movements: { items: [...movements.items, ...next.items], nextCursor: next.nextCursor } });
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setLoadingMore(false);
    }
  };

  return (
    <div className="space-y-5 p-5">
      <header>
        <h3 className="text-xl leading-tight font-semibold break-words">{product.name}</h3>
        <p className="text-sm text-ink-soft">{[isService ? "Servicio" : null, product.brand, product.lineName].filter(Boolean).join(" · ")}</p>
        {!isService && (
          <p className={`mt-2 font-display text-[3rem] leading-none font-semibold ${product.stock === 0 ? "text-danger" : low ? "text-warn" : ""}`}>
            {formatStock(product.stock, product.unit)}
          </p>
        )}
        {!isService && branches.length > 1 && (
          <div role="group" aria-label="Stock por sucursal" className="no-scrollbar mt-3 -mx-1 flex gap-1.5 overflow-x-auto px-1 py-0.5">
            {[{ id: null as string | null, name: "Todas" }, ...branches].map((branch) => {
              const selected = branch.id === branchId;
              return (
                <button
                  key={branch.id ?? "all"}
                  type="button"
                  aria-pressed={selected}
                  onClick={() => setBranchId(branch.id)}
                  className={`inline-flex h-9 shrink-0 items-center rounded-full border px-3 text-[13px] transition-colors ${
                    selected ? "border-ink bg-ink text-counter" : "border-rule bg-shelf-raised text-ink-mid hover:border-rule-strong hover:text-ink"
                  }`}
                >
                  {branch.name}
                </button>
              );
            })}
          </div>
        )}
        {!isService && product.inTransit > 0 && (
          <p className="mt-1 font-semibold text-notebook">En camino: {formatStock(product.inTransit, product.unit)}, sin contar en el stock</p>
        )}
        {low && <p className="mt-1 font-semibold text-warn">Quedan pocos: avisas desde {formatStock(product.minimumStock, product.unit)}</p>}
        {product.stockValueCents != null && !isService && <p className="mt-1 text-ink-soft">Costo de lo que tienes: {formatMoney(product.stockValueCents)}</p>}
      </header>

      <div className="grid grid-cols-2 gap-2">
        {canMoveStock && !isService && !archived && (
          <button type="button" onClick={() => onMove(product)} className="col-span-2 inline-flex h-13 items-center justify-center gap-2 rounded-xl bg-sign font-semibold text-on-sign hover:bg-sign-pressed">
            <ArrowLeftRight className="size-5" aria-hidden />
            Registrar entrada o salida
          </button>
        )}
        {!isService && !archived && (
          <a
            href={`/etiquetas?producto=${product.id}`}
            className="col-span-2 inline-flex h-12 items-center justify-center gap-2 rounded-xl border border-rule-strong font-semibold hover:border-ink"
          >
            <Tag className="size-4" aria-hidden />
            Imprimir etiquetas
          </a>
        )}
        {canManage && !archived && (
          <button type="button" onClick={() => onEdit(product)} className="inline-flex h-12 items-center justify-center gap-2 rounded-xl border border-rule-strong font-semibold hover:border-ink">
            <Pencil className="size-4" aria-hidden />
            Editar
          </button>
        )}
        {canManage &&
          (confirming ? (
            <button type="button" onClick={() => void changeStatus()} className="inline-flex h-12 items-center justify-center rounded-xl bg-danger/10 font-semibold text-danger">
              Sí, archivar
            </button>
          ) : (
            <button
              type="button"
              onClick={() => (archived ? void changeStatus() : setConfirming(true))}
              className="inline-flex h-12 items-center justify-center gap-2 rounded-xl border border-rule-strong font-semibold hover:border-ink"
            >
              {archived ? <ArchiveRestore className="size-4" aria-hidden /> : <Archive className="size-4" aria-hidden />}
              {archived ? "Restaurar" : "Archivar"}
            </button>
          ))}
      </div>
      <FormProblem message={problem} />

      <section aria-label="Precios">
        <h3 className="text-sm font-semibold text-ink-soft">Se vende</h3>
        <ul className="mt-1 divide-y divide-rule-soft border-y border-rule-soft">
          {product.presentations.map((item) => (
            <li key={item.id} className="flex items-baseline justify-between gap-3 py-2">
              <span className="min-w-0">{item.name}</span>
              <span className="font-display text-2xl font-semibold tabular">{formatMoney(item.priceCents)}</span>
            </li>
          ))}
        </ul>
      </section>

      {!archived && <PriceTiers key={`tiers-${product.id}`} businessId={businessId} productId={product.id} canManage={canManage} />}

      <RecordFields businessId={businessId} entity="products" recordId={product.id} canEdit={canManage && !archived} />

      {commissions && <CommissionRules businessId={businessId} productId={product.id} canManage={commissions.canManage && !archived} />}

      {product.variants.length > 1 && <StockGrid product={product} />}

      {product.lots.length > 0 && (
        <section aria-label="Lotes">
          <h3 className="text-sm font-semibold text-ink-soft">Lotes, primero el que vence antes</h3>
          <ul className="mt-1 divide-y divide-rule-soft border-y border-rule-soft">
            {product.lots.map((lot) => {
              const state = expiryState(lot.expiresOn, today, expiryAlertDays);
              return (
                <li key={lot.id} className="flex items-center justify-between gap-3 py-2">
                  <span className="min-w-0">
                    <span className={`block font-semibold ${state === "expired" ? "text-danger" : state === "soon" ? "text-warn" : ""}`}>
                      {lot.expiresOn ? `${state === "expired" ? "Venció" : "Vence"} ${formatDate(lot.expiresOn)}` : "Sin fecha"}
                    </span>
                    <span className="font-mono text-xs text-ink-soft">{lot.code}</span>
                  </span>
                  <span className="shrink-0 font-semibold tabular">{formatStock(lot.quantity, product.unit)}</span>
                </li>
              );
            })}
          </ul>
        </section>
      )}

      {product.serials.length > 0 && (
        <details>
          <summary className="flex h-11 cursor-pointer items-center font-semibold">{product.serials.length} números de serie disponibles</summary>
          <ul className="max-h-48 space-y-1 overflow-y-auto font-mono text-sm">
            {product.serials.map((serial) => (
              <li key={serial.id}>{serial.serial}</li>
            ))}
          </ul>
        </details>
      )}

      {(product.warrantyMonths || product.compatibility || product.requiresPrescription) && (
        <dl className="space-y-1 text-sm">
          {product.warrantyMonths && <div><dt className="inline text-ink-soft">Garantía: </dt><dd className="inline font-semibold">{product.warrantyMonths} meses</dd></div>}
          {product.compatibility && <div><dt className="inline text-ink-soft">Sirve para: </dt><dd className="inline font-semibold">{product.compatibility}</dd></div>}
          {product.requiresPrescription && <div className="font-semibold text-warn">Se vende solo con receta médica</div>}
          {product.controlled && <div className="font-semibold text-danger">Medicamento controlado: venta bloqueada</div>}
        </dl>
      )}

      {!archived && <AlternativesEditor key={product.id} businessId={businessId} productId={product.id} canManage={canManage} />}
      {!archived && !isService && <RecipeEditor key={`recipe-${product.id}`} businessId={businessId} productId={product.id} canManage={canManage} />}
      {!archived && (
        <ComboEditor key={`combo-${product.id}`} businessId={businessId} productId={product.id} service={product.kind === "SERVICE"} canManage={canManage} />
      )}
      {!archived && <ProductTaxEditor key={`tax-${product.id}`} businessId={businessId} productId={product.id} canManage={canManage} />}

      {!isService && (
        <section aria-label="Historial de movimientos" className="paper-shadow">
          <div className="torn-paper px-4 pt-5 pb-6">
            <h3 className="font-mono text-xs text-paper-ink-soft">HISTORIAL · {unitLabels[product.unit].name.toUpperCase()}</h3>
            <div className="dashed-rule mt-2" />
            {movements.items.length === 0 && <p className="pt-3 text-sm text-paper-ink-soft">Todavía no hay movimientos.</p>}
            <ol>
              {movements.items.map((movement) => (
                <li key={movement.id} className="border-b border-dashed border-paper-rule py-2.5 last:border-b-0">
                  <div className="flex items-baseline justify-between gap-3">
                    <span className="font-semibold">{MOVEMENT_LABELS[movement.type]}</span>
                    <span className={`font-mono font-semibold tabular ${movement.quantity > 0 ? "text-paper-stamp" : ""}`}>
                      {movement.quantity > 0 ? "+" : "−"}
                      {formatStock(Math.abs(movement.quantity), product.unit)}
                    </span>
                  </div>
                  <div className="flex items-baseline justify-between gap-3 text-xs text-paper-ink-soft">
                    <span className="min-w-0">
                      {dateTime.format(new Date(movement.occurredAt))}
                      {movement.actorName ? ` · ${movement.actorName}` : ""}
                    </span>
                    <span className="shrink-0 font-mono tabular">queda {formatStock(movement.balanceAfter, product.unit)}</span>
                  </div>
                  {(movement.lotCode || movement.serial || movement.note) && (
                    <p className="mt-0.5 font-mono text-xs break-words text-paper-ink-soft">
                      {[movement.lotCode, movement.serial, movement.note].filter(Boolean).join(" · ")}
                    </p>
                  )}
                </li>
              ))}
            </ol>
            {movements.nextCursor && (
              <button type="button" disabled={loadingMore} onClick={() => void loadMore()} className="mt-2 h-11 w-full font-semibold underline underline-offset-4">
                {loadingMore ? "Cargando" : "Ver movimientos anteriores"}
              </button>
            )}
          </div>
        </section>
      )}
    </div>
  );
}
