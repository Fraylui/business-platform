"use client";

import { ChevronUp, LoaderCircle } from "lucide-react";
import { AnimatePresence, MotionConfig, motion } from "motion/react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  addLine,
  applyQuotedPrice,
  buildLine,
  buildMiscLine,
  changeQuantity,
  creditSplit,
  needsChoice,
  nextPaymentMethod,
  parseDraft,
  provisionalSale,
  refreshPrices,
  repriceAll,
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
import { nextTierHint, type WholesalePricing } from "@/domain/wholesale";
import { isUnreachable, searchSnapshot } from "@/domain/offline";
import { api, ApiError, errorMessage, newIdempotencyKey, type CashStatus, type Me, type Sale, type SaleCatalogPage, type SaleItem, type SaleSettings, type WholesaleSnapshot } from "@/lib/api";
import { enqueue, latestSnapshotOf, keepSalesSafe, loadSnapshot, nextRef, saveSnapshot, snapshotKey, type CounterSnapshot } from "@/lib/offline-store";
import { useOfflineQueue } from "@/lib/offline-sync";
import { useActiveBusiness } from "@/state/active-business";
import { HoldForm } from "../layaways/hold-form";
import { Sheet } from "../sheet";
import { holdBlocker } from "@/domain/layaways";
import { CatalogShelf } from "./catalog-shelf";
import { CustomerForSale, type SaleCustomer } from "./customer-for-sale";
import { CreditPicker } from "./credit-picker";
import { ItemChooser } from "./item-chooser";
import { MiscItem } from "./misc-item";
import { OfflineStrip } from "./offline-strip";
import { OpenRegister } from "./open-register";
import { PaymentDock } from "./payment-dock";
import { ReceiptChoice } from "./receipt-choice";
import { receiptProblem, startingPick, toReceiptRequest, type ReceiptPick } from "@/domain/einvoice";
import type { ReceiptAvailability } from "@/lib/api";
import { PrintableTicket, SaleDone, SaleDoneBar } from "./sale-done";
import { SaleTape } from "./sale-tape";

interface Workplace {
  branchId: string;
  settings: SaleSettings;
  productLines: string[];
  canDiscount: boolean;
  canSellMisc: boolean;
  canLend: boolean;
  /** The business has prices by quantity and kinds of customer. */
  wholesale: boolean;
  /** The person may save the sale as a quote. */
  canQuote: boolean;
}

/** The catalog kept on the device is refreshed at most this often while the counter has a connection. */
const SNAPSHOT_EVERY_MS = 10 * 60_000;

/** Saves what the counter needs to keep selling without internet. A failure only means the next visit tries again. */
async function keepForOffline(businessId: string, personId: string, workplace: Workplace): Promise<void> {
  const key = snapshotKey(businessId, workplace.branchId, personId);
  const saved = await loadSnapshot(key);
  const fresh = saved && Date.now() - Date.parse(saved.savedAt) < SNAPSHOT_EVERY_MS;
  const items = fresh ? saved.items : await api.saleCatalogSnapshot(businessId, workplace.branchId);
  // Wholesale prices are renewed with the catalog, so a sale made without internet prices its lines as the server will.
  const wholesale = !workplace.wholesale ? null : fresh && saved.wholesale !== undefined ? saved.wholesale : await api.wholesaleSnapshot(businessId);
  await saveSnapshot({
    key,
    savedAt: fresh ? saved.savedAt : new Date().toISOString(),
    settings: workplace.settings,
    productLines: workplace.productLines,
    canDiscount: workplace.canDiscount,
    canSellMisc: workplace.canSellMisc,
    items,
    wholesale,
  });
}

function fromSnapshot(snapshot: CounterSnapshot): Workplace {
  return {
    branchId: snapshot.key.split("|")[1],
    settings: snapshot.settings,
    productLines: snapshot.productLines,
    canDiscount: snapshot.canDiscount,
    canSellMisc: snapshot.canSellMisc,
    canLend: false,
    wholesale: Boolean(snapshot.wholesale),
    canQuote: false,
  };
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
        const ready: Workplace = {
          branchId: branch.id,
          settings,
          productLines,
          canDiscount: Boolean(access.permissions.DISCOUNT_APPLY),
          canSellMisc: capabilities.enabled.includes("MISC_ITEMS") && Boolean(access.permissions.SALES_MISC_ITEM),
          canLend: capabilities.enabled.includes("CUSTOMER_CREDIT") && Boolean(access.permissions.CREDIT_AUTHORIZE),
          wholesale: capabilities.enabled.includes("WHOLESALE"),
          canQuote: capabilities.enabled.includes("WHOLESALE") && (access.owner || Boolean(access.permissions.QUOTES_CREATE)),
        };
        setWorkplace(ready);
        if (settings.allowOfflineSale) {
          keepSalesSafe();
          void keepForOffline(businessId, personId, ready).catch(() => undefined);
        }
      })
      .catch(async (failure: unknown) => {
        if (!active) return;
        const saved = isUnreachable(failure) ? await latestSnapshotOf(businessId, personId).catch(() => null) : null;
        if (!active) return;
        if (saved?.settings.allowOfflineSale) setWorkplace(fromSnapshot(saved));
        else if (isUnreachable(failure)) setBlocked("Sin internet. Este equipo aún no guardó tus productos: conéctate una vez para poder vender sin internet.");
        else setBlocked(errorMessage(failure));
      });
    return () => {
      active = false;
    };
  }, [businessId, personId, attempt]);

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
  const { branchId, settings, productLines, canDiscount, canSellMisc, canLend, wholesale: hasWholesale, canQuote } = workplace;
  const router = useRouter();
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
  const [wholesale, setWholesale] = useState<WholesaleSnapshot | null>(null);
  const [forWhom, setForWhom] = useState<SaleCustomer | null>(null);
  /** The quote this sale comes from; an expired one sells at today's prices. */
  const [fromQuote, setFromQuote] = useState<{ id: string; code: string; expired: boolean } | null>(null);
  const customerTypeId = forWhom?.typeId ?? null;
  const pricing = useMemo<WholesalePricing | null>(() => (wholesale ? { snapshot: wholesale, customerTypeId } : null), [wholesale, customerTypeId]);
  /** The kind of customer when wholesale prices arrive later than the choice of customer. */
  const typeRef = useRef<string | null>(null);
  /** Who the sale is for; every line already in the sale takes that customer's price. */
  const chooseCustomer = useCallback(
    (customer: SaleCustomer | null) => {
      typeRef.current = customer?.typeId ?? null;
      setForWhom(customer);
      setLines((current) => repriceAll(current, wholesale, customer?.typeId ?? null));
    },
    [wholesale],
  );

  const queue = useOfflineQueue(personId);
  const [reachable, setReachable] = useState(true);
  const snapshot = useRef<Promise<CounterSnapshot | null> | null>(null);
  /** The products kept on this device, read once and only when the server cannot answer. */
  const savedSnapshot = useCallback(async () => {
    snapshot.current ??= loadSnapshot(snapshotKey(businessId, branchId, personId)).catch(() => null);
    return snapshot.current;
  }, [businessId, branchId, personId]);
  const savedItems = useCallback(async () => (await savedSnapshot())?.items ?? null, [savedSnapshot]);

  // Wholesale prices come from the server, or from this device when there is no connection.
  useEffect(() => {
    if (!hasWholesale) return;
    let active = true;
    const arrive = (snapshot: WholesaleSnapshot | null) => {
      if (!active) return;
      setWholesale(snapshot);
      setLines((current) => repriceAll(current, snapshot, typeRef.current));
    };
    api.wholesaleSnapshot(businessId).then(arrive, async () => arrive((await savedSnapshot())?.wholesale ?? null));
    return () => {
      active = false;
    };
  }, [businessId, hasWholesale, savedSnapshot]);

  // "Vender esta proforma" opens the counter with ?proforma=<id>: its lines, its customer and its prices.
  useEffect(() => {
    const quoteId = new URLSearchParams(window.location.search).get("proforma");
    if (!quoteId || !hasWholesale) return;
    window.history.replaceState(null, "", "/");
    let active = true;
    void (async () => {
      try {
        const quote = await api.quote(businessId, quoteId);
        if (quote.status !== "OPEN" && quote.status !== "EXPIRED") {
          if (active) setNotice(`La proforma ${quote.code} ya se vendió o se anuló.`);
          return;
        }
        const [items, prices, customer] = await Promise.all([
          api.saleCatalogSnapshot(businessId, branchId),
          api.wholesaleSnapshot(businessId),
          quote.customerId ? api.customer(businessId, quote.customerId) : Promise.resolve(null),
        ]);
        if (!active) return;
        const who = customer ? { id: customer.id, name: customer.displayName, typeId: customer.customerTypeId ?? null, typeName: customer.customerTypeName ?? null } : null;
        const quotePricing = { snapshot: prices, customerTypeId: who?.typeId ?? null };
        const expired = quote.status === "EXPIRED";
        const loaded = quote.lines.flatMap((quoted) => {
          const item = items.find((candidate) => candidate.id === quoted.productId);
          if (!item) return [];
          const line = buildLine(item, { presentationId: quoted.presentationId, variantId: quoted.variantId, quantity: quoted.quantity }, quotePricing);
          return [expired ? line : applyQuotedPrice(line, quoted.unitPriceCents, quote.code)];
        });
        typeRef.current = who?.typeId ?? null;
        setWholesale(prices);
        setForWhom(who);
        setLines(loaded);
        setFromQuote({ id: quote.id, code: quote.code, expired });
        if (loaded.length < quote.lines.length) setNotice("Algunos productos de la proforma ya no están a la venta.");
      } catch (reason) {
        if (active) setNotice(errorMessage(reason));
      }
    })();
    return () => {
      active = false;
    };
  }, [businessId, branchId, hasWholesale]);

  const [savingQuote, setSavingQuote] = useState(false);
  /** Saves the sale on screen as a quote, with today's prices, and opens it to share or print. */
  const saveQuote = async () => {
    if (lines.some((current) => current.misc)) {
      setNotice("Los productos varios no van en una proforma. Quítalos o regístralos primero.");
      return;
    }
    setSavingQuote(true);
    try {
      const quote = await api.createQuote(businessId, {
        branchId,
        customerId: forWhom?.id,
        lines: lines.map((current) => ({
          productId: current.item.id,
          variantId: current.variantId,
          presentationId: current.presentationId,
          quantity: current.quantity,
          seenPriceCents: current.priceSource === "QUOTE" ? undefined : current.listPriceCents,
        })),
      });
      setLines([]);
      typeRef.current = null;
      setForWhom(null);
      setFromQuote(null);
      setFromQuote(null);
      router.push(`/ventas/proformas?id=${quote.id}`);
    } catch (reason) {
      setNotice(errorMessage(reason));
    } finally {
      setSavingQuote(false);
    }
  };

  const searchRef = useRef<HTMLInputElement>(null);
  const saleKey = useRef<string | null>(null);
  const request = useRef(0);
  const total = saleTotal(lines);
  // Without internet the register cannot be opened; the money of those sales is settled when they arrive.
  const needsRegister = Boolean(cash?.sessionRequired && !cash.currentSession) && reachable && queue.online;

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

  // When the connection comes back the counter asks the server again, which also clears the "Sin internet" strip.
  useEffect(() => {
    const back = () => {
      setCatalogVersion((version) => version + 1);
      loadCash();
    };
    window.addEventListener("online", back);
    return () => window.removeEventListener("online", back);
  }, [loadCash]);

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
          setReachable(true);
        })
        .catch(async (failure: unknown) => {
          const items = isUnreachable(failure) ? await savedItems() : null;
          if (current !== request.current) return;
          if (items) {
            setReachable(false);
            setPage({ items: searchSnapshot(items, query, { line, brand }), frequent: false });
            setOtherItems([]);
            setCatalogError(null);
          } else {
            setCatalogError(errorMessage(failure));
          }
        })
        .finally(() => {
          if (current === request.current) setLoading(false);
        });
    }, query ? 180 : 0);
    return () => window.clearTimeout(timer);
  }, [businessId, branchId, query, line, brand, catalogVersion, savedItems]);

  const add = useCallback(
    (item: SaleItem, choice: LineChoice) => {
      const verdict = sellVerdict(item, settings.allowSaleWithoutStock);
      if (!verdict.sellable) {
        setNotice(verdict.reason);
        return;
      }
      if (verdict.warning) setNotice(verdict.warning);
      setLastSale(null);
      // Adding more of a line already in the sale can reach a price by quantity, so the sale is priced again.
      setLines((current) => repriceAll(addLine(current, buildLine(item, { ...choice, attendedBy: item.service ? personId : null }, pricing)), wholesale, customerTypeId));
      setQuery("");
    },
    [customerTypeId, personId, pricing, settings.allowSaleWithoutStock, wholesale],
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
      const result = await api.saleCatalog(businessId, branchId, { search: code }).catch(async (failure: unknown) => {
        const items = isUnreachable(failure) ? await savedItems() : null;
        if (!items) throw failure;
        setReachable(false);
        return { items: searchSnapshot(items, code), frequent: false };
      });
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
    setLines((current) => repriceAll(refreshPrices(current, results.flatMap((result) => result.items)), wholesale, customerTypeId));
  }, [businessId, branchId, lines, wholesale, customerTypeId]);

  // Electronic receipts appear only for a business with the extra and its setup complete.
  const [availability, setAvailability] = useState<ReceiptAvailability | null>(null);
  useEffect(() => {
    let active = true;
    api.receiptAvailability(businessId, branchId).then(
      (loaded) => active && setAvailability(loaded),
      () => active && setAvailability(null),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId]);
  const receiptAvailable = Boolean(availability?.enabled && (availability.receipt || availability.invoice));
  const startingReceipt = useMemo(
    () => startingPick(availability?.defaultDocument, { receipt: Boolean(availability?.receipt), invoice: Boolean(availability?.invoice) }),
    [availability],
  );
  // The pick starts from the business default and resets when that default changes.
  const [picked, setPicked] = useState<{ from: ReceiptPick; pick: ReceiptPick }>({ from: startingReceipt, pick: startingReceipt });
  const receiptPick = picked.from === startingReceipt ? picked.pick : startingReceipt;
  const setReceiptPick = useCallback((pick: ReceiptPick) => setPicked({ from: startingReceipt, pick }), [startingReceipt]);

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
    const missing = receiptAvailable ? receiptProblem(receiptPick, total, credit?.customerName ?? null) : null;
    if (missing) {
      setNotice(missing);
      return;
    }
    setBusy(true);
    saleKey.current ??= newIdempotencyKey();
    try {
      const owed = credit ? { customerId: credit.customerId, amountCents: split.creditCents } : null;
      const input = { ...toSaleInput(lines, branchId, { ...payment, tenderedCents }, owed, { customerId: forWhom?.id, quoteId: fromQuote?.id }), receipt: receiptAvailable ? toReceiptRequest(receiptPick) : undefined };
      const sale = await api.sell(businessId, input, saleKey.current).catch(async (failure: unknown) => {
        if (!isUnreachable(failure) || !settings.allowOfflineSale) throw failure;
        setReachable(false);
        if (owed) throw new ApiError(0, "CREDIT_NEEDS_CONNECTION", "Sin internet no se puede fiar. Cobra el total o espera la conexión.");
        // The sale already happened: it waits on this device, with its own key, until the server takes it once.
        const ref = await nextRef();
        const soldAt = new Date().toISOString();
        await enqueue({
          ref,
          businessId,
          personId,
          idempotencyKey: saleKey.current ?? newIdempotencyKey(),
          input: { ...input, offline: { ref, soldAt } },
          soldAt,
          totalCents: total,
          summary: lines.map((current) => current.item.name).join(", "),
          failure: null,
        });
        return provisionalSale(lines, branchId, { ...payment, tenderedCents }, ref, soldAt);
      });
      if (!sale.offlineRef || sale.number > 0) setReachable(true);
      setLastSale(sale);
      setLines([]);
      setCredit(null);
      typeRef.current = null;
      setForWhom(null);
      setPayment(startingPayment);
      setReceiptPick(startingReceipt);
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
  }, [branchId, busy, businessId, credit, forWhom, fromQuote, lines, loadCash, needsRegister, payment, personId, receiptAvailable, receiptPick, setReceiptPick, settings.allowOfflineSale, startingPayment,
    startingReceipt, total, typed, updatePrices]);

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
      onChange={(key, direction) => setLines((current) => changeQuantity(current, key, direction, pricing))}
      onPrice={(key, cents) => setLines((current) => setUnitPrice(current, key, cents))}
      onClear={() => {
        setLines([]);
        setFromQuote(null);
      }}
      hintFor={(line) => (wholesale && !line.misc ? nextTierHint(wholesale.tiersByPresentation[line.presentationId] ?? [], line.quantity) : null)}
    />
  );
  const forWhomRow = hasWholesale && (
    <>
      <CustomerForSale businessId={businessId} customer={forWhom} onChange={chooseCustomer} searchable={reachable} />
      {fromQuote && (
        <p role="status" className={`mt-1 rounded-lg px-3 py-2 text-sm font-semibold ${fromQuote.expired ? "bg-warn-wash text-warn" : "bg-stamp-wash text-stamp"}`}>
          {fromQuote.expired ? "Esta proforma venció: se usan los precios de hoy." : `Vendiendo la proforma ${fromQuote.code}.`}
        </p>
      )}
    </>
  );
  const quoteButton = canQuote && lines.length > 0 && !fromQuote && (
    <button
      type="button"
      disabled={savingQuote || !reachable}
      onClick={() => void saveQuote()}
      className="mt-2 h-11 w-full shrink-0 rounded-xl border border-rule-strong text-sm font-semibold hover:border-ink disabled:opacity-50"
    >
      {savingQuote ? "Guardando proforma…" : "Guardar como proforma"}
    </button>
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
      receiptBlocked={receiptAvailable && receiptProblem(receiptPick, total, credit?.customerName ?? null) !== null}
      receiptSlot={
        receiptAvailable && availability ? (
          <ReceiptChoice
            businessId={businessId}
            pick={receiptPick}
            totalCents={total}
            allowReceipt={availability.receipt}
            allowInvoice={availability.invoice}
            lentTo={credit?.customerName ?? null}
            onChange={setReceiptPick}
          />
        ) : undefined
      }
    />
  );
  const units = lines.length;

  return (
    <div className="mx-auto flex w-full max-w-[100rem] flex-col">
      <OfflineStrip queue={queue} reachable={reachable} personId={personId} />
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
                {forWhomRow}
                {tape}
                {quoteButton}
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
          {forWhomRow}
          {tape}
          {quoteButton}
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
