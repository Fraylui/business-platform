import { formatDate } from "./inventory";
import { formatMoney } from "./money";
import type { QuoteDetail, QuoteStatus } from "@/lib/api";

/** Said, exactly, on every quote: it is a price offer, never a receipt. */
export const QUOTE_NOTICE = "Proforma. No es comprobante de pago";

const STATUS_LABELS: Record<QuoteStatus, string> = {
  OPEN: "Vigente",
  EXPIRED: "Vencida",
  CONVERTED: "Convertida en venta",
  VOIDED: "Anulada",
};

export const QUOTE_STATUSES: QuoteStatus[] = ["OPEN", "EXPIRED", "CONVERTED", "VOIDED"];

export function quoteStatusLabel(status: QuoteStatus): string {
  return STATUS_LABELS[status];
}

/** Quantities travel in thousandths: 12 000 is "12", 1 500 is "1.5". */
function units(thousandths: number): string {
  return (thousandths / 1000).toLocaleString("es-PE", { maximumFractionDigits: 3, useGrouping: false });
}

function description(line: QuoteDetail["lines"][number]): string {
  return `${line.productName} (${line.presentationName})`;
}

/** Who the quote is for, with their mobile when there is one; null when it is for nobody in particular. */
function forWhom(quote: QuoteDetail): string | null {
  const name = quote.customerName?.trim() || null;
  const phone = quote.buyer?.phone?.trim() || null;
  const parts = [name, phone].filter(Boolean);
  return parts.length > 0 ? parts.join(" · ") : null;
}

/** The summary the buyer gets by WhatsApp, ready to send. */
export function quoteWhatsappText(quote: QuoteDetail, tradeName: string): string {
  const lines = quote.lines.map((line) => `${units(line.quantity)} × ${description(line)}: ${formatMoney(line.totalCents)}`);
  return [
    `*${tradeName}*`,
    `Proforma ${quote.code}`,
    "",
    ...lines,
    "",
    `*Total: ${formatMoney(quote.totalCents)}* (IGV incluido)`,
    `Válida hasta el ${formatDate(quote.validUntil)}`,
    "",
    QUOTE_NOTICE,
  ].join("\n");
}

export interface QuotePrintLine {
  description: string;
  quantity: string;
  unitPrice: string;
  total: string;
  /** The normal price when the quote offers a lower one, to show it struck through. */
  normalPrice: string | null;
}

export interface QuotePrintModel {
  tradeName: string;
  title: string;
  notice: string;
  taxNote: string;
  validity: string;
  forWhom: string | null;
  lines: QuotePrintLine[];
  total: string;
}

/** What the printed quote shows, the same on a ticket and on an A4 sheet. */
export function quotePrintModel(quote: QuoteDetail, tradeName: string): QuotePrintModel {
  return {
    tradeName,
    title: `Proforma ${quote.code}`,
    notice: QUOTE_NOTICE,
    taxNote: "Precios con IGV incluido",
    validity: `Válida hasta el ${formatDate(quote.validUntil)}`,
    forWhom: forWhom(quote),
    lines: quote.lines.map((line) => ({
      description: description(line),
      quantity: units(line.quantity),
      unitPrice: formatMoney(line.unitPriceCents),
      total: formatMoney(line.totalCents),
      normalPrice: line.unitPriceCents < line.normalPriceCents ? formatMoney(line.normalPriceCents) : null,
    })),
    total: formatMoney(quote.totalCents),
  };
}

/** A link that opens WhatsApp with the text ready; with a Peruvian mobile it goes straight to that chat. */
export function whatsappLink(text: string, phone: string | null | undefined): string {
  const digits = (phone ?? "").replace(/\D/g, "");
  const to = digits.length === 9 ? `51${digits}` : digits.length === 11 && digits.startsWith("51") ? digits : "";
  return `https://wa.me/${to}?text=${encodeURIComponent(text)}`;
}
