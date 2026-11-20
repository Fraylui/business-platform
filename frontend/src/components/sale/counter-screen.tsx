"use client";

import { ChevronUp, LoaderCircle } from "lucide-react";
import { AnimatePresence, MotionConfig, motion } from "motion/react";
import Link from "next/link";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  addLine,
  buildLine,
  buildMiscLine,
  changeQuantity,
  creditSplit,
  needsChoice,
  nextPaymentMethod,
  parseDraft,
  refreshPrices,
  saleTotal,
  sellVerdict,
  setUnitPrice,
  toSaleInput,
  type CounterLine,
  type CreditChoice,
  type LineChoice,
  type PaymentChoice,
} from "@/domain/counter";
import { formatMoney, parseMoney } from "@/domain/money";
import { api, ApiError, errorMessage, newIdempotencyKey, type CashStatus, type Me, type Sale, type SaleCatalogPage, type SaleItem, type SaleSettings } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { HoldForm } from "../layaways/hold-form";
import { Sheet } from "../sheet";
import { holdBlocker } from "@/domain/layaways";
import { CatalogShelf } from "./catalog-shelf";
import { CreditPicker } from "./credit-picker";
import { ItemChooser } from "./item-chooser";
import { MiscItem } from "./misc-item";
import { OpenRegister } from "./open-register";
import { PaymentDock } from "./payment-dock";
import { PrintableTicket, SaleDone, SaleDoneBar } from "./sale-done";
import { SaleTape } from "./sale-tape";

interface Workplace {
  branchId: string;
  settings: SaleSettings;
  productLines: string[];
  canDiscount: boolean;
  canSellMisc: boolean;
  canLend: boolean;
}

const draftKey = (businessId: string, personId: string) => `counter-sale:${businessId}:${personId}`;

function readDraft(key: string): CounterLine[] {
  try {
    return parseDraft(window.sessionStorage.getItem(key));
  } catch {
    return [];
  }
}

export function CounterScreen({ me }: { me: Me }) {
  const { business } = useActiveBusiness();
  if (!business) {
    return (
      <main className="grid min-h-[70dvh] place-items-center px-4 text-center">
        <p className="text-lg font-semibold">Todavía no perteneces a un negocio.</p>
      </main>
    );
  }
  return <BusinessCounter key={business.id} businessId={business.id} tradeName={business.tradeName} personId={me.person.id} />;
}

function BusinessCounter({ businessId, tradeName, personId }: { businessId: string; tradeName: string; personId: string }) {
  const [workplace, setWorkplace] = useState<Workplace | null>(null);
  const [blocked, setBlocked] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId), api.saleSettings(businessId), api.productLines(businessId), api.capabilities(businessId)])
      .then(([access, branches, settings, productLines, capabilities]) => {
        if (!active) return;
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        const branch = allowed.find((option) => option.main) ?? allowed[0];
        if (!access.permissions.SALES_SELL || !branch) {
          setBlocked("Tu rol no tiene permiso para vender en este negocio.");
          return;
        }
        setWorkplace({
          branchId: branch.id,
          settings,
          productLines,
          canDiscount: Boolean(access.permissions.DISCOUNT_APPLY),
          canSellMisc: capabilities.enabled.includes("MISC_ITEMS") && Boolean(access.permissions.SALES_MISC_ITEM),
          canLend: capabilities.enabled.includes("CUSTOMER_CREDIT") && Boolean(access.permissions.CREDIT_AUTHORIZE),
        });
      })
      .catch((failure: unknown) => {
        if (active) setBlocked(errorMessage(failure));
      });
    return () => {
      active = false;
    };
  }, [businessId, attempt]);

  if (blocked) {
    return (
      <main className="grid min-h-[70dvh] place-items-center px-4 text-center">
        <div>
          <p className="font-display text-2xl font-semibold tracking-tight">No se puede vender</p>
          <p className="mx-auto mt-2 max-w-sm text-ink-mid">{blocked}</p>
          <div className="mt-4 flex justify-center gap-2">
            <button
              type="button"
              onClick={() => {
                setBlocked(null);
                setAttempt(attempt + 1);
              }}
              className="h-12 rounded-xl bg-ink px-6 font-semibold text-counter"
            >
              Reintentar
            </button>
            <Link href="/productos" className="grid h-12 place-items-center rounded-xl border border-rule px-6 font-semibold">
              Ver productos
            </Link>
          </div>
        </div>
      </main>
    );
  }
  if (!workplace) {
    return (
      <main className="grid min-h-[70dvh] place-items-center" aria-busy="true">
        <LoaderCircle className="size-7 animate-spin text-ink-soft" aria-label="Preparando el mostrador" />
      </main>
    );
  }
  return (
    <MotionConfig reducedMotion="user">
      <Counter businessId={businessId} tradeName={tradeName} personId={personId} workplace={workplace} />
    </MotionConfig>
  );
}

function Counter({ businessId, tradeName, personId, workplace }: { businessId: string; tradeName: string; personId: string; workplace: Workplace }) {
  const { branchId, settings, productLines, canDiscount, canSellMisc, canLend } = workplace;
  const storageKey = draftKey(businessId, personId);
  const startingPayment = useMemo<PaymentChoice>(() => ({ method: settings.defaultPaymentMethod, tenderedCents: null, walletConfirmed: false }), [settings.defaultPaymentMethod]);

  const [lines, setLines] = useState<CounterLine[]>(() => readDraft(storageKey));
  const [query, setQuery] = useState("");
  const [line, setLine] = useState<string | null>(null);
  const [brand, setBrand] = useState<string | null>(null);
  const [page, setPage] = useState<SaleCatalogPage>({ items: [], frequent: false });
  const [otherItems, setOtherItems] = useState<SaleItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [catalogError, setCatalogError] = useState<string | null>(null);
  const [catalogVersion, setCatalogVersion] = useState(0);
  const [choosing, setChoosing] = useState<{ item: SaleItem; presentationId?: string } | null>(null);
  const [payment, setPayment] = useState(startingPayment);
  const [typed, setTyped] = useState("");
  const [busy, setBusy] = useState(false);
  const [lastSale, setLastSale] = useState<Sale | null>(null);
  const [viewingSale, setViewingSale] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [cash, setCash] = useState<CashStatus | null>(null);
  const [openingRegister, setOpeningRegister] = useState(false);
  const [miscName, setMiscName] = useState<string | null>(null);
  const [credit, setCredit] = useState<CreditChoice | null>(null);
  const [pickingCustomer, setPickingCustomer] = useState(false);
  const [holding, setHolding] = useState(false);

  const searchRef = useRef<HTMLInputElement>(null);
  const saleKey = useRef<string | null>(null);
  const request = useRef(0);
  const total = saleTotal(lines);
  const needsRegister = Boolean(cash?.sessionRequired && !cash.currentSession);

  useEffect(() => {
    saleKey.current = null;
    try {
      window.sessionStorage.setItem(storageKey, JSON.stringify(lines));
    } catch {
      // The sale still works while this page stays open.
    }
  }, [lines, payment, typed, storageKey]);

  useEffect(() => {
    if (!notice) return;
    const timer = window.setTimeout(() => setNotice(null), 3200);
    return () => window.clearTimeout(timer);
  }, [notice]);

  const loadCash = useCallback(() => {
    api.cashStatus(businessId, branchId).then(setCash).catch(() => undefined);
  }, [businessId, branchId]);

  useEffect(loadCash, [loadCash]);

  useEffect(() => {
    const current = ++request.current;
    const timer = window.setTimeout(() => {
      setLoading(true);
      api
        .saleCatalog(businessId, branchId, { search: query.trim(), line: line ?? undefined, brand: brand ?? undefined })
        .then(async (result) => {
          const everything = result.frequent ? await api.saleCatalog(businessId, branchId, { everything: true }) : null;
          if (current !== request.current) return;
          const shown = new Set(result.items.map((item) => item.id));
          setPage(result);
          setOtherItems(everything?.items.filter((item) => !shown.has(item.id)) ?? []);
          setCatalogError(null);
        })
        .catch((failure: unknown) => {
          if (current === request.current) setCatalogError(errorMessage(failure));
        })
        .finally(() => {
          if (current === request.current) setLoading(false);
        });
    }, query ? 180 : 0);
    return () => window.clearTimeout(timer);
  }, [businessId, branchId, query, line, brand, catalogVersion]);

  const add = useCallback(
    (item: SaleItem, choice: LineChoice) => {
      const verdict = sellVerdict(item, settings.allowSaleWithoutStock);
      if (!verdict.sellable) {
        setNotice(verdict.reason);
        return;
      }
      if (verdict.warning) setNotice(verdict.warning);
      setLastSale(null);
      setLines((current) => addLine(current, buildLine(item, { ...choice, attendedBy: item.service ? personId : null })));
      setQuery("");
    },
    [personId, settings.allowSaleWithoutStock],
  );

  const pick = useCallback(
    (item: SaleItem, presentationId?: string) => {
      const verdict = sellVerdict(item, settings.allowSaleWithoutStock);
      if (!verdict.sellable) {
        setNotice(verdict.reason);
        return;
      }
      if (needsChoice(item)) setChoosing({ item, presentationId });
      else add(item, { presentationId });
    },
    [add, settings.allowSaleWithoutStock],
  );

  /** A scanner types fast and presses Enter, so this always searches what is written right now. */
  const submitSearch = async (text: string) => {
    const code = text.trim();
    if (!code) return;
    request.current += 1;
    try {
      const result = await api.saleCatalog(businessId, branchId, { search: code });
      const exact = result.items.find((item) => item.presentations.some((option) => option.barcode === code) || item.variants.some((option) => option.barcode === code));
      const first = exact ?? result.items.find((item) => sellVerdict(item, settings.allowSaleWithoutStock).sellable);
      if (!first) {
        setPage(result);
        if (canSellMisc && result.items.length === 0) setMiscName(code);
        else setNotice(`No encontramos “${code}”.`);
        return;
      }
      pick(first, exact?.presentations.find((option) => option.barcode === code)?.id);
      setQuery("");
    } catch (failure) {
      setNotice(errorMessage(failure));
    }
  };

  const updatePrices = useCallback(async () => {
    const names = [...new Set(lines.map((current) => current.item.name))];
    const results = await Promise.all(names.map((name) => api.saleCatalog(businessId, branchId, { search: name })));
    setLines((current) => refreshPrices(current, results.flatMap((result) => result.items)));
  }, [businessId, branchId, lines]);

  const charge = useCallback(async () => {
    if (busy || lines.length === 0) return;
    if (needsRegister) {
      setOpeningRegister(true);
      return;
    }
    const split = credit ? creditSplit(total, credit.paidNowCents) : { paidCents: total, creditCents: 0 };
    const tenderedCents = typed ? parseMoney(typed) : payment.tenderedCents;
    if (split.paidCents > 0 && payment.method === "CASH" && ((typed && tenderedCents === null) || (tenderedCents !== null && tenderedCents < split.paidCents))) {
      setNotice("El monto recibido no alcanza.");
      return;
    }
    setBusy(true);
    saleKey.current ??= newIdempotencyKey();
    try {
      const owed = credit ? { customerId: credit.customerId, amountCents: split.creditCents } : null;
      const sale = await api.sell(businessId, toSaleInput(lines, branchId, { ...payment, tenderedCents }, owed), saleKey.current);
      setLastSale(sale);
      setLines([]);
      setCredit(null);
      setPayment(startingPayment);
      setTyped("");
      setViewingSale(false);
      setCatalogVersion((version) => version + 1);
      searchRef.current?.focus({ preventScroll: true });
    } catch (failure) {
      if (failure instanceof ApiError && failure.code === "PRICE_CHANGED") {
        await updatePrices().catch(() => undefined);
        setNotice("Un precio cambió. Revisa el nuevo total antes de cobrar.");
      } else if (failure instanceof ApiError && failure.code === "CASH_SESSION_REQUIRED") {
        loadCash();
        setOpeningRegister(true);
      } else {
        setNotice(errorMessage(failure));
      }
    } finally {
      setBusy(false);
    }
  }, [branchId, busy, businessId, credit, lines, loadCash, needsRegister, payment, startingPayment, total, typed, updatePrices]);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "F2") {
        event.preventDefault();
        searchRef.current?.focus();
        searchRef.current?.select();
      }
      if (event.key === "F4") {
        event.preventDefault();
        setPayment((current) => ({ method: nextPaymentMethod(current.method), tenderedCents: null, walletConfirmed: false }));
        setTyped("");
      }
      if (event.key === "F8") {
        event.preventDefault();
        void charge();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [charge]);

  const tape = (
    <SaleTape
      lines={lines}
      tradeName={tradeName}
      canDiscount={canDiscount}
      onChange={(key, direction) => setLines((current) => changeQuantity(current, key, direction))}
      onPrice={(key, cents) => setLines((current) => setUnitPrice(current, key, cents))}
      onClear={() => setLines([])}
    />
  );
  const dock = lines.length > 0 && (
    <PaymentDock
      key={credit?.customerId ?? "paid"}
      totalCents={total}
      payment={payment}
      typed={typed}
      busy={busy}
      onPayment={setPayment}
      onTyped={setTyped}
      onCharge={() => void charge()}
      canLend={canLend}
      credit={credit}
      onStartCredit={() => setPickingCustomer(true)}
      onCredit={setCredit}
      onHold={holdBlocker(lines) === null ? () => setHolding(true) : undefined}
    />
  );
  const units = lines.length;

  return (
    <div className="mx-auto flex w-full max-w-[100rem] flex-col">
      {needsRegister && (
        <div className="flex items-center justify-between gap-3 bg-warn-wash px-4 py-2 sm:px-6" role="status">
          <p className="font-semibold text-warn">Abre la caja para poder cobrar.</p>
          <button type="button" onClick={() => setOpeningRegister(true)} className="h-11 shrink-0 rounded-lg bg-ink px-4 font-semibold text-counter">
            Abrir caja
          </button>
        </div>
      )}

      <main className="grid flex-1 grid-cols-1 gap-x-8 px-4 sm:px-6 lg:grid-cols-[minmax(0,1fr)_24rem]">
        <CatalogShelf
          searchRef={searchRef}
          query={query}
          line={line}
          brand={brand}
          lines={productLines}
          items={page.items}
          otherItems={otherItems}
          frequent={page.frequent}
          loading={loading}
          error={catalogError}
          allowWithoutStock={settings.allowSaleWithoutStock}
          countInSale={(productId) => lines.filter((current) => current.item.id === productId).reduce((count, current) => count + Math.ceil(current.quantity / 1000), 0)}
          onQuery={setQuery}
          onSubmit={(text) => void submitSearch(text)}
          onLine={setLine}
          onBrand={setBrand}
          onPick={pick}
          onRetry={() => setCatalogVersion((version) => version + 1)}
          onMisc={canSellMisc ? (name) => setMiscName(name) : undefined}
        />

        <aside aria-label="Venta en curso" className="hidden lg:block">
          <div className="sticky top-0 flex max-h-[calc(100dvh-3rem)] flex-col py-3">
            {lastSale && lines.length === 0 ? (
              <div className="no-scrollbar min-h-0 overflow-y-auto">
                <SaleDone sale={lastSale} tradeName={tradeName} />
              </div>
            ) : (
              <>
                {tape}
                <div className="shrink-0">{dock}</div>
              </>
            )}
          </div>
        </aside>
      </main>

      <div className="fixed inset-x-0 bottom-0 z-30 lg:hidden">
        {lastSale && lines.length === 0 ? (
          <SaleDoneBar sale={lastSale} tradeName={tradeName} onClose={() => setLastSale(null)} />
        ) : (
          <div className="torn-top bg-paper pt-3 pb-[max(0.625rem,env(safe-area-inset-bottom))] text-paper-ink shadow-float">
            <div className="flex items-center gap-2 px-3">
              <button
                type="button"
                onClick={() => setViewingSale(true)}
                className="flex h-14 min-w-0 flex-1 items-center gap-2 rounded-lg px-1 text-left"
                aria-label={`Ver venta. ${units} productos, total ${formatMoney(total)}`}
              >
                <ChevronUp className="size-5 shrink-0 text-paper-ink-soft" aria-hidden />
                <span className="min-w-0">
                  <span className="block font-mono text-xs text-paper-ink-soft tabular">
                    {units} {units === 1 ? "PRODUCTO" : "PRODUCTOS"}
                  </span>
                  <span className="block font-display text-[1.75rem] leading-none font-semibold whitespace-nowrap tabular">{formatMoney(total)}</span>
                </span>
              </button>
              <button
                type="button"
                onClick={() => setViewingSale(true)}
                disabled={lines.length === 0}
                className="h-14 shrink-0 rounded-xl bg-sign px-6 font-display text-lg font-semibold text-on-sign transition-colors active:bg-sign-pressed disabled:bg-paper-well disabled:text-paper-well-ink"
              >
                Cobrar
              </button>
            </div>
          </div>
        )}
      </div>

      {lastSale && <PrintableTicket sale={lastSale} tradeName={tradeName} />}

      <Sheet open={viewingSale} title="Venta en curso" onClose={() => setViewingSale(false)}>
        <div className="bg-counter p-4">
          {tape}
          {dock}
        </div>
      </Sheet>

      <ItemChooser
        item={choosing?.item ?? null}
        presentationId={choosing?.presentationId}
        takenSerials={lines.flatMap((current) => (current.serial ? [current.serial] : []))}
        onClose={() => setChoosing(null)}
        onConfirm={(item, choice) => {
          setChoosing(null);
          add(item, choice);
        }}
      />

      <HoldForm
        open={holding}
        businessId={businessId}
        branchId={branchId}
        lines={lines}
        totalCents={total}
        onClose={() => setHolding(false)}
        onNeedsRegister={() => {
          setHolding(false);
          loadCash();
          setOpeningRegister(true);
        }}
        onHeld={(held) => {
          setHolding(false);
          setViewingSale(false);
          setLines([]);
          setPayment(startingPayment);
          setTyped("");
          setCatalogVersion((version) => version + 1);
          setNotice(`Separado ${held.code} para ${held.customerName}. Queda por pagar ${formatMoney(held.balanceCents)}.`);
        }}
      />

      <CreditPicker
        open={pickingCustomer}
        businessId={businessId}
        onClose={() => setPickingCustomer(false)}
        onPick={(customer) => {
          setPickingCustomer(false);
          setCredit({
            customerId: customer.id,
            customerName: customer.displayName,
            balanceCents: customer.balanceCents,
            limitCents: customer.creditLimitCents,
            paidNowCents: 0,
          });
        }}
      />

      <MiscItem
        open={miscName !== null}
        suggestedName={miscName ?? ""}
        onClose={() => setMiscName(null)}
        onAdd={(name, priceCents, quantity) => {
          setMiscName(null);
          setLastSale(null);
          setLines((current) => addLine(current, buildMiscLine(name, priceCents, quantity)));
          setQuery("");
          searchRef.current?.focus({ preventScroll: true });
        }}
      />

      <OpenRegister
        open={openingRegister}
        businessId={businessId}
        branchId={branchId}
        onClose={() => setOpeningRegister(false)}
        onOpened={() => {
          setOpeningRegister(false);
          loadCash();
        }}
      />

      <div className="pointer-events-none fixed inset-x-0 top-3 z-50 flex justify-center px-4" aria-live="assertive">
        <AnimatePresence>
          {notice && (
            <motion.p
              initial={{ opacity: 0, y: -10 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -6 }}
              transition={{ duration: 0.15 }}
              className="rounded-xl bg-ink px-4 py-3 font-semibold text-counter shadow-float"
            >
              {notice}
            </motion.p>
          )}
        </AnimatePresence>
      </div>
    </div>
  );
}
