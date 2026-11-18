"use client";

import { ALargeSmall, ArrowLeftRight, ChevronUp } from "lucide-react";
import { AnimatePresence, MotionConfig, motion } from "motion/react";
import { useCallback, useEffect, useRef, useState } from "react";
import type { SampleBusiness } from "@/data/businesses";
import {
  daySummary,
  defaultSelection,
  formatMoney,
  needsChoice,
  saleTotal,
  type CatalogItem,
  type CompletedSale,
  type Payment,
  type SaleRejection,
  type Selection,
} from "@/domain/sale";
import { saveTrial, useCounter } from "@/state/use-counter";
import { BusinessPicker } from "./business-picker";
import { CheckoutSheet } from "./checkout-sheet";
import { DaySheet } from "./day-sheet";
import { OptionSheet } from "./option-sheet";
import { ReceiptSheet } from "./receipt-sheet";
import { SaleStrip } from "./sale-strip";
import { Sheet } from "./sheet";
import { Shelf } from "./shelf";

const rejectionMessage: Record<SaleRejection, string> = {
  out_of_stock: "No hay más stock de este producto.",
  serial_taken: "Esa unidad ya está en la venta.",
  empty_sale: "Agrega un producto antes de cobrar.",
  insufficient_cash: "El monto recibido no alcanza.",
  credit_limit: "Este cliente superaría su límite de fiado.",
  unknown_customer: "Elige un cliente para fiar.",
};

const TEXT_SIZES = ["normal", "large", "extra"] as const;
type TextSize = (typeof TEXT_SIZES)[number];
const TEXT_SIZE_KEY = "sales-counter:v1:text-size";

function rememberedTextSize(): TextSize {
  try {
    const stored = window.localStorage.getItem(TEXT_SIZE_KEY) as TextSize | null;
    return stored && TEXT_SIZES.includes(stored) ? stored : "normal";
  } catch {
    return "normal";
  }
}

export function CounterApp() {
  const [business, setBusiness] = useState<SampleBusiness | null>(null);
  const [textSize, setTextSize] = useState<TextSize>(rememberedTextSize);

  useEffect(() => {
    document.documentElement.dataset.textSize = textSize;
    try {
      window.localStorage.setItem(TEXT_SIZE_KEY, textSize);
    } catch {
      // The size still applies for this visit.
    }
  }, [textSize]);

  const cycleTextSize = () => setTextSize(TEXT_SIZES[(TEXT_SIZES.indexOf(textSize) + 1) % TEXT_SIZES.length]);

  return (
    <MotionConfig reducedMotion="user">
      {business ? (
        <Counter
          key={business.id}
          business={business}
          textSize={textSize}
          onCycleTextSize={cycleTextSize}
          onLeave={() => setBusiness(null)}
        />
      ) : (
        <BusinessPicker onPick={setBusiness} />
      )}
    </MotionConfig>
  );
}

interface CounterProps {
  business: SampleBusiness;
  textSize: TextSize;
  onCycleTextSize: () => void;
  onLeave: () => void;
}

function Counter({ business, textSize, onCycleTextSize, onLeave }: CounterProps) {
  const counter = useCounter(business);
  const [choosing, setChoosing] = useState<CatalogItem | null>(null);
  const [checkingOut, setCheckingOut] = useState(false);
  const [viewingStrip, setViewingStrip] = useState(false);
  const [viewingDay, setViewingDay] = useState(false);
  const [lastSale, setLastSale] = useState<CompletedSale | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [trialsVersion, setTrialsVersion] = useState(0);

  const trial = useRef({ startedAt: 0, taps: 0, finished: false });

  useEffect(() => {
    trial.current.startedAt = Date.now();
    const countTap = () => {
      trial.current.taps += 1;
    };
    window.addEventListener("pointerdown", countTap);
    return () => window.removeEventListener("pointerdown", countTap);
  }, []);

  useEffect(() => {
    if (!notice) return;
    const timer = window.setTimeout(() => setNotice(null), 2800);
    return () => window.clearTimeout(timer);
  }, [notice]);

  const total = saleTotal(counter.lines);
  const units = counter.lines.reduce((count, line) => count + line.quantity, 0);
  const today = daySummary(counter.sales);

  const openCheckout = useCallback(() => {
    if (counter.lines.length === 0) {
      setNotice(rejectionMessage.empty_sale);
      return;
    }
    setViewingStrip(false);
    setCheckingOut(true);
  }, [counter.lines.length]);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "F2") {
        event.preventDefault();
        openCheckout();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [openCheckout]);

  const addItem = (item: CatalogItem, selection: Selection) => {
    const rejection = counter.add(item, selection);
    if (rejection) setNotice(rejectionMessage[rejection]);
  };

  const pickItem = (item: CatalogItem) => {
    if (needsChoice(item) || item.requiresPrescription) setChoosing(item);
    else addItem(item, defaultSelection(item));
  };

  const changeLine = (lineId: string, delta: number) => {
    const rejection = counter.change(lineId, delta);
    if (rejection) setNotice(rejectionMessage[rejection]);
  };

  const pay = (payment: Payment) => {
    const result = counter.checkout(payment);
    if (!result.ok) {
      setNotice(rejectionMessage[result.reason]);
      return;
    }
    setCheckingOut(false);
    setLastSale(result.sale);
    if (!trial.current.finished) {
      trial.current.finished = true;
      saveTrial({
        businessName: business.activity,
        seconds: Math.round((Date.now() - trial.current.startedAt) / 1000),
        taps: trial.current.taps,
        method: payment.method,
        finishedAt: result.sale.soldAt,
      });
      setTrialsVersion((version) => version + 1);
    }
  };

  const strip = (
    <SaleStrip lines={counter.lines} tradeName={business.tradeName} onChange={changeLine} onClear={counter.clear} />
  );

  return (
    <div className="mx-auto flex min-h-dvh w-full max-w-[100rem] flex-col">
      <header className="flex items-center justify-between gap-2 border-b border-rule px-4 py-1.5 sm:px-6">
        <button
          type="button"
          onClick={onLeave}
          className="flex h-12 min-w-0 items-center gap-2 rounded-lg text-left"
          aria-label={`Cambiar de negocio. Negocio actual: ${business.tradeName}`}
        >
          <ArrowLeftRight className="size-4 shrink-0 text-ink-soft" aria-hidden />
          <span className="line-clamp-2 font-display text-xl leading-none font-extrabold tracking-wide uppercase sm:text-2xl">
            {business.tradeName}
          </span>
        </button>

        <div className="flex shrink-0 items-center gap-1">
          <button
            type="button"
            onClick={onCycleTextSize}
            aria-label={`Cambiar tamaño de letra. Tamaño actual: ${textSize === "normal" ? "normal" : textSize === "large" ? "grande" : "muy grande"}`}
            className="grid size-11 place-items-center rounded-lg text-ink-mid transition-colors hover:bg-well"
          >
            <ALargeSmall className="size-5" aria-hidden />
          </button>
          <button
            type="button"
            onClick={() => setViewingDay(true)}
            className="flex h-11 items-center gap-1.5 rounded-lg px-2 whitespace-nowrap transition-colors hover:bg-well"
          >
            <span className="sr-only text-sm font-semibold text-ink-soft sm:not-sr-only">Hoy</span>
            <span className="font-mono font-semibold tabular">{formatMoney(today.soldCents)}</span>
          </button>
        </div>
      </header>

      <main className="grid flex-1 grid-cols-1 gap-x-8 px-4 sm:px-6 lg:grid-cols-[minmax(0,1fr)_23.5rem]">
        <Shelf catalog={business.catalog} inventory={counter.inventory} lines={counter.lines} onPick={pickItem} />

        <aside aria-label="Venta en curso" className="hidden lg:block">
          <div className="sticky top-3 flex max-h-[calc(100dvh-5rem)] flex-col py-3">
            <div className="no-scrollbar -mx-2 min-h-0 flex-1 overflow-y-auto px-2 pb-3">{strip}</div>
            <button
              type="button"
              onClick={openCheckout}
              disabled={counter.lines.length === 0}
              className="flex h-16 shrink-0 items-center justify-between rounded-xl bg-sign px-5 font-display text-3xl font-black tracking-wide text-on-sign uppercase transition-colors hover:bg-sign-pressed disabled:bg-well disabled:text-ink-faint"
            >
              Cobrar
              <kbd className="font-mono text-xs font-medium opacity-80">F2</kbd>
            </button>
          </div>
        </aside>
      </main>

      {/* Phones keep the sale one tap away, on a strip torn from the printer. */}
      <div className="fixed inset-x-0 bottom-0 z-30 lg:hidden">
        <div className="torn-top bg-paper pt-3 pb-[max(0.625rem,env(safe-area-inset-bottom))] text-paper-ink shadow-float">
          <div className="flex items-center gap-2 px-3">
            <button
              type="button"
              onClick={() => setViewingStrip(true)}
              className="flex h-14 min-w-0 flex-1 items-center gap-2 rounded-lg px-1 text-left"
              aria-label={`Ver venta. ${units} ítems, total ${formatMoney(total)}`}
            >
              <ChevronUp className="size-5 shrink-0 text-paper-ink-soft" aria-hidden />
              <span className="min-w-0">
                <span className="block font-mono text-xs text-paper-ink-soft tabular">
                  {units} {units === 1 ? "ÍTEM" : "ÍTEMS"}
                </span>
                <span className="block font-display text-[1.75rem] leading-none font-black whitespace-nowrap tabular">{formatMoney(total)}</span>
              </span>
            </button>
            <button
              type="button"
              onClick={openCheckout}
              disabled={counter.lines.length === 0}
              className="h-14 shrink-0 rounded-xl bg-sign px-6 font-display text-3xl font-black tracking-wide text-on-sign uppercase transition-colors active:bg-sign-pressed disabled:bg-paper-well disabled:text-paper-well-ink"
            >
              Cobrar
            </button>
          </div>
        </div>
      </div>

      <Sheet open={viewingStrip} title="Venta en curso" onClose={() => setViewingStrip(false)}>
        <div className="bg-counter p-4">
          {strip}
          <button
            type="button"
            onClick={openCheckout}
            disabled={counter.lines.length === 0}
            className="mt-3 h-16 w-full rounded-xl bg-sign font-display text-3xl font-black tracking-wide text-on-sign uppercase transition-colors active:bg-sign-pressed disabled:bg-well disabled:text-ink-faint"
          >
            Cobrar
          </button>
        </div>
      </Sheet>

      <OptionSheet
        item={choosing}
        catalog={business.catalog}
        inventory={counter.inventory}
        lines={counter.lines}
        onClose={() => setChoosing(null)}
        onConfirm={(item, selection) => {
          setChoosing(null);
          addItem(item, selection);
        }}
      />

      <CheckoutSheet
        open={checkingOut}
        totalCents={total}
        customers={counter.customers}
        onClose={() => setCheckingOut(false)}
        onPay={pay}
      />

      <ReceiptSheet
        sale={lastSale}
        receiptNumber={counter.sales.length}
        business={business}
        customers={counter.customers}
        onNext={() => setLastSale(null)}
      />

      <DaySheet
        open={viewingDay}
        sales={counter.sales}
        trialsVersion={trialsVersion}
        onClose={() => setViewingDay(false)}
        onReset={counter.reset}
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
