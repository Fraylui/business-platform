"use client";

import { Copy, MessageCircle, Printer, ShoppingBasket } from "lucide-react";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { FormProblem } from "@/components/inventory/controls";
import { quotePrintModel, quoteStatusLabel, quoteWhatsappText, whatsappLink, type QuotePrintModel } from "@/domain/quotes";
import { api, errorMessage, type QuoteDetail } from "@/lib/api";

interface QuoteDetailProps {
  businessId: string;
  tradeName: string;
  quote: QuoteDetail;
  canQuote: boolean;
  canSell: boolean;
  onChanged: (quote: QuoteDetail, message: string) => void;
}

/** One quote on paper, with what can be done with it: share it, print it, sell it, make another like it or void it. */
export function QuoteCard({ businessId, tradeName, quote, canQuote, canSell, onChanged }: QuoteDetailProps) {
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [voiding, setVoiding] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const model = quotePrintModel(quote, tradeName);
  const sellable = quote.status === "OPEN" || quote.status === "EXPIRED";

  const act = async (work: () => Promise<QuoteDetail>, message: (next: QuoteDetail) => string) => {
    setBusy(true);
    setFailure(null);
    try {
      const next = await work();
      onChanged(next, message(next));
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setBusy(false);
      setVoiding(false);
    }
  };

  return (
    <div className="space-y-4 p-4 sm:p-5">
      <div className="paper-shadow">
        <QuotePaper model={model} status={quoteStatusLabel(quote.status)} />
      </div>
      {quote.status === "EXPIRED" && (
        <p className="rounded-lg bg-warn-wash px-3 py-2 text-sm font-semibold text-warn">Esta proforma venció: al venderla se usan los precios de hoy.</p>
      )}

      <div className="grid grid-cols-2 gap-2">
        <a
          href={whatsappLink(quoteWhatsappText(quote, tradeName), quote.buyer?.phone)}
          target="_blank"
          rel="noopener noreferrer"
          className="flex h-12 items-center justify-center gap-2 rounded-xl border border-rule-strong font-semibold hover:border-ink"
        >
          <MessageCircle className="size-4" aria-hidden />
          WhatsApp
        </a>
        <PrintButtons />
      </div>

      {sellable && canSell && (
        <button
          type="button"
          onClick={() => router.push(`/?proforma=${quote.id}`)}
          className="flex h-[52px] w-full items-center justify-center gap-2 rounded-xl bg-sign text-lg font-semibold text-on-sign"
        >
          <ShoppingBasket className="size-5" aria-hidden />
          Vender esta proforma
        </button>
      )}

      {canQuote && (
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            disabled={busy}
            onClick={() => void act(() => api.duplicateQuote(businessId, quote.id), (next) => `Proforma ${next.code} creada con los precios de hoy.`)}
            className="flex h-11 items-center gap-2 rounded-lg px-3 font-semibold hover:bg-shelf disabled:opacity-50"
          >
            <Copy className="size-4" aria-hidden />
            Duplicar
          </button>
          {sellable &&
            (voiding ? (
              <span className="flex items-center gap-2">
                <span className="text-sm text-ink-mid">¿Anular {quote.code}?</span>
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => void act(() => api.voidQuote(businessId, quote.id), (next) => `Proforma ${next.code} anulada.`)}
                  className="h-11 rounded-lg bg-danger px-3 font-semibold text-counter disabled:opacity-50"
                >
                  Anular
                </button>
                <button type="button" onClick={() => setVoiding(false)} className="h-11 rounded-lg px-3 font-semibold hover:bg-shelf">
                  No
                </button>
              </span>
            ) : (
              <button type="button" onClick={() => setVoiding(true)} className="h-11 rounded-lg px-3 font-semibold text-danger hover:bg-shelf">
                Anular
              </button>
            ))}
        </div>
      )}
      <FormProblem message={failure} />

      <div className="hidden print:block">
        <QuotePaper model={model} status={null} printable />
      </div>
    </div>
  );
}

/** Ticket for the thermal printer, or an A4 sheet to print or save as PDF. */
function PrintButtons() {
  const print = (format: "ticket" | "a4") => {
    let page: HTMLStyleElement | null = null;
    if (format === "a4") {
      page = document.createElement("style");
      page.textContent = "@media print { @page { size: A4; margin: 14mm; } #printable-quote { width: 100% !important; font-size: 11pt; } }";
      document.head.appendChild(page);
    }
    const cleanUp = () => {
      page?.remove();
      window.removeEventListener("afterprint", cleanUp);
    };
    window.addEventListener("afterprint", cleanUp);
    window.print();
  };
  return (
    <div className="flex overflow-hidden rounded-xl border border-rule-strong">
      <button type="button" onClick={() => print("ticket")} className="flex h-12 flex-1 items-center justify-center gap-2 font-semibold hover:bg-shelf">
        <Printer className="size-4" aria-hidden />
        Ticket
      </button>
      <button type="button" onClick={() => print("a4")} className="h-12 border-l border-rule-strong px-3 font-semibold hover:bg-shelf">
        A4
      </button>
    </div>
  );
}

function QuotePaper({ model, status, printable }: { model: QuotePrintModel; status: string | null; printable?: boolean }) {
  return (
    <div id={printable ? "printable-quote" : undefined} className="torn-paper px-4 pt-6 pb-7 font-mono text-[0.8125rem]">
      <p className="text-center font-sans text-base font-semibold">{model.tradeName}</p>
      <p className="mt-1 text-center text-sm font-semibold">{model.title.toUpperCase()}</p>
      {status && <p className="mt-0.5 text-center font-sans text-xs text-paper-ink-soft">{status}</p>}
      <div className="dashed-rule my-2.5" />
      {model.forWhom && <p>Para: {model.forWhom}</p>}
      <p className="text-paper-ink-soft">{model.validity}</p>
      <div className="dashed-rule my-2.5" />
      <ul className="space-y-1.5">
        {model.lines.map((line, index) => (
          <li key={index}>
            <div className="flex justify-between gap-3">
              <span>
                {line.quantity} x {line.description}
              </span>
              <span className="whitespace-nowrap tabular">{line.total}</span>
            </div>
            <p className="text-xs text-paper-ink-soft">
              {line.normalPrice && (
                <>
                  <s className="mr-1">{line.normalPrice}</s>
                  <span className="sr-only">precio normal, ahora </span>
                </>
              )}
              {line.unitPrice} c/u
            </p>
          </li>
        ))}
      </ul>
      <div className="dashed-rule my-2.5" />
      <p className="flex justify-between font-sans text-lg font-semibold">
        <span>Total</span>
        <span className="font-mono whitespace-nowrap tabular">{model.total}</span>
      </p>
      <p className="text-xs text-paper-ink-soft">{model.taxNote}</p>
      <div className="dashed-rule my-2.5" />
      <p className="text-center font-sans text-sm font-semibold">{model.notice}</p>
    </div>
  );
}
