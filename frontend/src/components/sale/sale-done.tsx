"use client";

import { Printer, Share2, X } from "lucide-react";
import { methodLabel, ONE, ticketText } from "@/domain/counter";
import { formatMoney } from "@/domain/money";
import { QrCode } from "@/components/ui/qr-code";
import { DOCUMENT_TITLES, receiptStatus } from "@/domain/einvoice";
import type { IssuedReceipt, Sale } from "@/lib/api";

const DOCUMENT_NAMES: Record<string, string> = { DNI: "DNI", RUC: "RUC", FOREIGNER_CARD: "C.E.", PASSPORT: "Pasaporte" };

/** What the electronic receipt adds to the paper: who issues it, what it is, and its tax breakdown. */
function ReceiptHeader({ receipt, tradeName }: { receipt: IssuedReceipt; tradeName: string }) {
  const title = DOCUMENT_TITLES[receipt.kind] ?? "Comprobante electrónico";
  return (
    <div className="text-center">
      <p className="font-sans text-base font-semibold">{tradeName}</p>
      {receipt.issuerName && receipt.issuerName !== tradeName && <p className="text-xs">{receipt.issuerName}</p>}
      <p className="text-xs">RUC {receipt.issuerRuc}</p>
      {receipt.issuerAddress && <p className="text-xs text-paper-ink-soft">{receipt.issuerAddress}</p>}
      <p className="mt-2 text-sm font-semibold uppercase">{title}</p>
      <p className="text-sm font-semibold">{receipt.series}-{String(receipt.number).padStart(8, "0")}</p>
    </div>
  );
}

function ReceiptBuyer({ receipt }: { receipt: IssuedReceipt }) {
  if (receipt.buyer.documentType === "NONE") return null;
  return (
    <p className="text-paper-ink-soft">
      Cliente: {receipt.buyer.name} · {DOCUMENT_NAMES[receipt.buyer.documentType] ?? "Doc."} {receipt.buyer.documentNumber}
    </p>
  );
}

function ReceiptTaxes({ receipt }: { receipt: IssuedReceipt }) {
  const rows: [string, number][] = [
    ["Op. gravada", receipt.taxedCents],
    ["Op. exonerada", receipt.exemptCents],
    ["Op. inafecta", receipt.unaffectedCents],
    ["IGV", receipt.taxCents],
    ["ICBPER (bolsas)", receipt.bagTaxCents],
  ];
  return (
    <div className="mb-1.5 space-y-0.5 text-paper-ink-soft">
      {rows
        .filter(([label, cents]) => cents > 0 || label === "IGV")
        .map(([label, cents]) => (
          <p key={label} className="flex justify-between">
            <span>{label}</span>
            <span className="tabular">{formatMoney(cents)}</span>
          </p>
        ))}
    </div>
  );
}

const dueFormat = new Intl.DateTimeFormat("es-PE", { day: "numeric", month: "short", year: "numeric", timeZone: "UTC" });

/** An invoice says how it is paid: in cash, or on credit with what is owed and when (SUNAT asks for it). */
function ReceiptPayment({ receipt }: { receipt: IssuedReceipt }) {
  if (receipt.kind !== "INVOICE") return null;
  if (!receipt.creditCents || !receipt.creditDue) {
    return <p className="text-paper-ink-soft">Forma de pago: Contado</p>;
  }
  return (
    <div className="text-paper-ink-soft">
      <p>Forma de pago: Crédito</p>
      <p className="flex justify-between gap-3">
        <span>Cuota 1 · vence {dueFormat.format(new Date(`${receipt.creditDue}T00:00:00Z`))}</span>
        <span className="tabular">{formatMoney(receipt.creditCents)}</span>
      </p>
    </div>
  );
}

function ReceiptFooter({ receipt }: { receipt: IssuedReceipt }) {
  const title = (DOCUMENT_TITLES[receipt.kind] ?? "comprobante electrónico").toLowerCase();
  return (
    <div className="flex items-center gap-3">
      <QrCode value={receipt.qr} label={`Código QR de ${receipt.series}-${receipt.number}`} className="size-24 shrink-0" />
      <p className="min-w-0 text-[11px] leading-snug text-paper-ink-soft">
        Representación impresa de la {title}. Consúltala en sunat.gob.pe.
        <span className="mt-1 block break-all">Resumen: {receipt.digest}</span>
      </p>
    </div>
  );
}

const dateFormat = new Intl.DateTimeFormat("es-PE", { dateStyle: "short", timeStyle: "short", timeZone: "America/Lima" });

async function share(sale: Sale, tradeName: string) {
  const text = ticketText(sale, tradeName);
  if (typeof navigator.share === "function") {
    try {
      await navigator.share({ title: sale.code, text });
      return;
    } catch (error) {
      if (error instanceof DOMException && error.name === "AbortError") return;
    }
  }
  window.open(`https://wa.me/?text=${encodeURIComponent(text)}`, "_blank", "noopener,noreferrer");
}

function Receipt({ sale, tradeName, animated, printable }: { sale: Sale; tradeName: string; animated?: boolean; printable?: boolean }) {
  const waiting = !sale.payment.walletConfirmed;
  const credit = sale.credit;
  const paidNow = sale.payment.amountCents > 0;
  const stamp = waiting ? "Por confirmar" : credit ? (paidNow ? "Pago parcial" : "Fiado") : "Pagado";
  return (
    <div id={printable ? "printable-receipt" : undefined} className={`torn-paper px-4 pt-6 pb-7 font-mono text-[0.8125rem] ${animated ? "printing" : ""}`}>
      {sale.receipt ? (
        <ReceiptHeader receipt={sale.receipt} tradeName={tradeName} />
      ) : (
        <>
          <p className="text-center font-sans text-base font-semibold">{tradeName}</p>
          <p className="mt-1 text-center text-sm font-semibold">CONTROL INTERNO</p>
        </>
      )}
      {sale.number === 0 && <p className="mt-0.5 text-center text-xs text-paper-ink-soft">Guardada sin internet · sube sola al volver la conexión</p>}
      <div className="dashed-rule my-2.5" />
      <div className="flex justify-between gap-3 text-paper-ink-soft">
        {/* An electronic receipt has its own number above; the internal code would only confuse the customer. */}
        <span>{sale.receipt ? "Fecha de emisión" : sale.code}</span>
        <span>{dateFormat.format(new Date(sale.receipt?.issuedAt ?? sale.soldAt))}</span>
      </div>
      {sale.soldByName && <p className="text-paper-ink-soft">Atendió: {sale.soldByName}</p>}
      {sale.receipt && <ReceiptBuyer receipt={sale.receipt} />}
      <div className="dashed-rule my-2.5" />
      <ul className="space-y-1.5">
        {sale.lines.map((line) => (
          <li key={line.id}>
            <div className="flex justify-between gap-3">
              <span>
                {line.quantity / ONE} x {line.productName}
              </span>
              <span className="tabular">{formatMoney(line.totalCents)}</span>
            </div>
            <p className="text-xs text-paper-ink-soft">{[line.presentationName, ...line.serials].join(" · ")}</p>
          </li>
        ))}
      </ul>
      <div className="dashed-rule my-2.5" />
      {sale.discountCents > 0 && (
        <p className="flex justify-between">
          <span>Descuento</span>
          <span className="tabular">-{formatMoney(sale.discountCents)}</span>
        </p>
      )}
      {sale.receipt && <ReceiptTaxes receipt={sale.receipt} />}
      <div className="flex items-end justify-between">
        <span className="font-semibold">TOTAL</span>
        <span className="font-display text-[2rem] leading-none font-semibold">{formatMoney(sale.totalCents)}</span>
      </div>
      {credit && (
        <div className="mt-2 space-y-0.5">
          {paidNow && (
            <p className="flex justify-between">
              <span>Pagado</span>
              <span className="tabular">{formatMoney(sale.payment.amountCents)}</span>
            </p>
          )}
          <p className="flex justify-between font-semibold">
            <span>Fiado</span>
            <span className="tabular">{formatMoney(credit.amountCents)}</span>
          </p>
          <p className="flex justify-between gap-3 text-paper-ink-soft">
            <span className="min-w-0">Saldo de {credit.customerName}</span>
            <span className="shrink-0 tabular">{formatMoney(credit.balanceAfterCents)}</span>
          </p>
        </div>
      )}
      <div className="mt-2 flex items-center justify-between gap-3 overflow-x-clip">
        <div className="min-w-0 text-paper-ink-soft">
          {paidNow && <p>Pago: {methodLabel(sale.payment.method)}</p>}
          {sale.payment.changeCents > 0 && <p>Vuelto: {formatMoney(sale.payment.changeCents)}</p>}
        </div>
        <span
          aria-hidden
          className={`stamped shrink-0 rounded-md border-[3px] px-2 py-0.5 text-center font-display text-2xl leading-tight font-semibold tracking-wider ${
            waiting || credit ? "border-paper-notebook text-paper-notebook" : "border-paper-stamp text-paper-stamp"
          }`}
        >
          {stamp}
        </span>
      </div>
      <div className="dashed-rule my-2.5" />
      {sale.receipt ? (
        <>
          <ReceiptPayment receipt={sale.receipt} />
          <div className="dashed-rule my-2.5" />
          <ReceiptFooter receipt={sale.receipt} />
        </>
      ) : (
        <p className="text-center text-xs text-paper-ink-soft">No es comprobante de pago</p>
      )}
    </div>
  );
}

/** Where the receipt stands with SUNAT, for whoever reprints it. */
function ReceiptState({ receipt }: { receipt: IssuedReceipt }) {
  const state = receiptStatus(receipt.status);
  const tone = state.tone === "stamp" ? "bg-stamp-wash text-stamp" : state.tone === "danger" ? "bg-danger/10 text-danger" : "bg-notebook-wash text-notebook";
  return <p className={`rounded-lg px-3 py-2 text-sm font-semibold ${tone}`}>{state.label}</p>;
}

function Actions({ sale, tradeName }: { sale: Sale; tradeName: string }) {
  const actionClass = "flex h-13 items-center justify-center gap-2 rounded-xl border border-rule bg-shelf-raised font-semibold shadow-lift transition-colors hover:border-rule-strong";
  return (
    <div className="grid grid-cols-2 gap-2">
      <button type="button" onClick={() => window.print()} className={actionClass}>
        <Printer className="size-4.5" aria-hidden />
        Imprimir
      </button>
      <button type="button" onClick={() => void share(sale, tradeName)} className={actionClass}>
        <Share2 className="size-4.5" aria-hidden />
        Compartir
      </button>
    </div>
  );
}

function ChangeDue({ cents }: { cents: number }) {
  return (
    <div className="flex items-baseline justify-between gap-3 rounded-xl bg-stamp-wash px-4 py-2.5 text-stamp" role="status">
      <span className="text-lg font-semibold whitespace-nowrap">Dar de vuelto</span>
      <span className="font-display text-5xl leading-none font-semibold whitespace-nowrap tabular">{formatMoney(cents)}</span>
    </div>
  );
}

/** The finished sale on wide screens. The next product simply starts a new one. */
export function SaleDone({ sale, tradeName }: { sale: Sale; tradeName: string }) {
  return (
    <div className="space-y-3">
      {sale.payment.changeCents > 0 && <ChangeDue cents={sale.payment.changeCents} />}
      <div className="paper-shadow">
        <Receipt sale={sale} tradeName={tradeName} animated />
      </div>
      <Actions sale={sale} tradeName={tradeName} />
      <p className="text-center text-sm text-ink-soft">Toca otro producto para seguir vendiendo.</p>
    </div>
  );
}

/** On phones the result stays small, so the shelf remains ready for the next customer. */
export function SaleDoneBar({ sale, tradeName, onClose }: { sale: Sale; tradeName: string; onClose: () => void }) {
  return (
    <div className="border-t border-rule bg-shelf px-3 pt-2 pb-[max(0.625rem,env(safe-area-inset-bottom))] shadow-float">
      <div className="flex items-center justify-between gap-2">
        <p className="min-w-0 truncate font-semibold">
          Venta registrada <span className="font-mono text-sm text-ink-soft">{sale.code}</span>
        </p>
        <button type="button" onClick={onClose} aria-label="Cerrar resumen" className="grid size-11 shrink-0 place-items-center rounded-lg text-ink-soft">
          <X className="size-5" aria-hidden />
        </button>
      </div>
      {sale.payment.changeCents > 0 && (
        <div className="mb-2">
          <ChangeDue cents={sale.payment.changeCents} />
        </div>
      )}
      <Actions sale={sale} tradeName={tradeName} />
    </div>
  );
}

/** The one copy that reaches the printer, on any screen size. */
export function PrintableTicket({ sale, tradeName }: { sale: Sale; tradeName: string }) {
  return (
    <div className="hidden print:block">
      <Receipt sale={sale} tradeName={tradeName} printable />
    </div>
  );
}

/** A past sale, to hand the ticket out again. */
export function SaleTicket({ sale, tradeName }: { sale: Sale; tradeName: string }) {
  return (
    <div className="space-y-3">
      <div className="paper-shadow">
        <Receipt sale={sale} tradeName={tradeName} />
      </div>
      {sale.receipt && <ReceiptState receipt={sale.receipt} />}
      <Actions sale={sale} tradeName={tradeName} />
    </div>
  );
}
