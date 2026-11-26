import { formatMoney } from "./money";
import { priceFor, type PriceSource, type WholesalePricing, type WholesaleSnapshot } from "./wholesale";
import type { PaymentMethod, Sale, SaleInput, SaleItem } from "@/lib/api";

/** Quantities travel in thousandths, so a quarter kilo is exactly 250. */
export const ONE = 1000;

export const PAYMENT_METHODS: { id: PaymentMethod; label: string }[] = [
  { id: "CASH", label: "Efectivo" },
  { id: "YAPE", label: "Yape" },
  { id: "PLIN", label: "Plin" },
  { id: "TRANSFER", label: "Transferencia" },
  { id: "CARD", label: "Tarjeta" },
];

const UNIT_LABELS: Record<SaleItem["unit"], string> = { UNIT: "und.", KILOGRAM: "kg", LITER: "L", METER: "m" };
const BILLS = [1000, 2000, 5000, 10000, 20000];

export interface CounterLine {
  key: string;
  item: SaleItem;
  variantId: string;
  variantName: string | null;
  presentationId: string;
  presentationName: string;
  factor: number;
  /** The price the line starts from: the wholesale price when one applies. A discount by hand goes below it. */
  listPriceCents: number;
  unitPriceCents: number;
  /** Today's normal price, shown struck through when a wholesale price applies. */
  normalPriceCents: number;
  priceSource: PriceSource;
  /** Why the price dropped, such as "Desde 12 u."; null at the normal price. */
  priceLabel: string | null;
  quantity: number;
  serial: string | null;
  prescriptionVerified: boolean;
  attendedBy: string | null;
  /** Sold before it was registered: no stock, no discount and no product on the server. */
  misc?: boolean;
}

export const MISC_NAME_MAX = 80;

export interface LineChoice {
  presentationId?: string;
  variantId?: string;
  serial?: string;
  quantity?: number;
  prescriptionVerified?: boolean;
  attendedBy?: string | null;
}

export type SellVerdict = { sellable: true; warning: string | null } | { sellable: false; reason: string };

/** Decides what happens when someone taps a product, whatever kind of business it belongs to. */
export function sellVerdict(item: SaleItem, allowWithoutStock: boolean): SellVerdict {
  if (item.availability === "AVAILABLE" || item.availability === "SERVICE") return { sellable: true, warning: null };
  if (item.availability === "BLOCKED") return { sellable: false, reason: "Medicamento controlado: su venta aún no está habilitada." };
  if (item.availability === "EXPIRED") return { sellable: false, reason: "Lo que queda está vencido y no se puede vender." };
  if (item.tracking !== "NONE") return { sellable: false, reason: "No hay unidades registradas para vender." };
  if (!allowWithoutStock) return { sellable: false, reason: "No hay stock de este producto." };
  return { sellable: true, warning: "Vendido sin stock: quedará por regularizar." };
}

export function availabilityLabel(item: SaleItem): string {
  switch (item.availability) {
    case "SERVICE":
      return "Servicio";
    case "EXPIRED":
      return "Vencido";
    case "BLOCKED":
      return "Controlado: venta bloqueada";
    case "OUT_OF_STOCK":
      return "Agotado";
    case "NEVER_STOCKED":
      return "Sin stock registrado";
    default:
      return `Quedan ${formatQuantity(item.available, item.unit)}`;
  }
}

/** Only asks something when the answer is really needed. */
export function needsChoice(item: SaleItem): boolean {
  return item.variants.length > 1 || item.tracking === "SERIAL" || item.requiresPrescription || item.unit !== "UNIT";
}

export function formatQuantity(thousandths: number, unit: SaleItem["unit"]): string {
  const value = thousandths / ONE;
  const text = Number.isInteger(value) ? value.toString() : value.toFixed(3).replace(/0+$/, "");
  return `${text} ${UNIT_LABELS[unit]}`;
}

export function buildLine(item: SaleItem, choice: LineChoice = {}, pricing: WholesalePricing | null = null): CounterLine {
  const presentation = item.presentations.find((option) => option.id === choice.presentationId) ?? item.presentations[0];
  const variant = item.variants.find((option) => option.id === choice.variantId) ?? item.variants[0];
  const serial = choice.serial ?? null;
  const quantity = choice.quantity ?? ONE;
  const priced = priceFor(pricing, presentation.priceCents, presentation.id, quantity);
  return {
    key: [item.id, variant.id, presentation.id, serial ?? ""].join("|"),
    item,
    variantId: variant.id,
    variantName: item.variants.length > 1 ? variant.name : null,
    presentationId: presentation.id,
    presentationName: presentation.name,
    factor: presentation.factor,
    listPriceCents: priced.priceCents,
    unitPriceCents: priced.priceCents,
    normalPriceCents: presentation.priceCents,
    priceSource: priced.source,
    priceLabel: priced.label,
    quantity,
    serial,
    prescriptionVerified: choice.prescriptionVerified ?? false,
    attendedBy: choice.attendedBy ?? null,
  };
}

function cleanName(name: string): string {
  return name.trim().replace(/\s+/g, " ");
}

export function isSellableMisc(name: string, priceCents: number | null): boolean {
  const clean = cleanName(name);
  return clean.length > 0 && clean.length <= MISC_NAME_MAX && priceCents !== null && priceCents > 0;
}

/** Something the business sells but has not registered yet. It behaves like a product without stock control. */
export function buildMiscLine(name: string, priceCents: number, quantity = ONE): CounterLine {
  const clean = cleanName(name);
  const key = ["misc", clean.toLocaleLowerCase("es-PE"), priceCents].join("|");
  return {
    key,
    item: {
      id: key,
      service: true,
      name: clean,
      brand: "",
      lineName: "",
      unit: "UNIT",
      tracking: "NONE",
      requiresPrescription: false,
      warrantyMonths: 0,
      compatibility: "",
      availability: "SERVICE",
      available: 0,
      nearestExpiry: "",
      alternatives: [],
      variantAxes: [],
      variants: [{ id: key, name: "Única", barcode: "", available: 0, serials: [], values: [] }],
      presentations: [{ id: key, name: "Unidad", factor: ONE, priceCents, barcode: "" }],
    },
    variantId: key,
    variantName: null,
    presentationId: key,
    presentationName: "Unidad",
    factor: ONE,
    listPriceCents: priceCents,
    unitPriceCents: priceCents,
    normalPriceCents: priceCents,
    priceSource: "NORMAL",
    priceLabel: null,
    quantity,
    serial: null,
    prescriptionVerified: false,
    attendedBy: null,
    misc: true,
  };
}

export function addLine(lines: CounterLine[], line: CounterLine): CounterLine[] {
  const existing = lines.find((candidate) => candidate.key === line.key);
  if (!existing) return [...lines, line];
  if (line.serial) return lines;
  return lines.map((candidate) => (candidate.key === line.key ? { ...candidate, quantity: candidate.quantity + line.quantity } : candidate));
}

function stepOf(line: CounterLine): number {
  return line.item.unit === "UNIT" ? ONE : ONE / 4;
}

export function changeQuantity(lines: CounterLine[], key: string, direction: 1 | -1, pricing: WholesalePricing | null = null): CounterLine[] {
  return lines.flatMap((line) => {
    if (line.key !== key) return [line];
    if (line.serial && direction > 0) return [line];
    const quantity = line.quantity + stepOf(line) * direction;
    return quantity > 0 ? [reprice({ ...line, quantity }, pricing)] : [];
  });
}

/**
 * The line at the price that applies now. A discount by hand stays, unless the new price is already lower; without a
 * discount the line simply takes the new price. A line sold before it was registered keeps the price typed for it.
 */
function reprice(line: CounterLine, pricing: WholesalePricing | null): CounterLine {
  if (line.misc || line.priceSource === "QUOTE") return line;
  const priced = priceFor(pricing, line.normalPriceCents, line.presentationId, line.quantity);
  const discounted = line.unitPriceCents < line.listPriceCents;
  return {
    ...line,
    listPriceCents: priced.priceCents,
    unitPriceCents: discounted ? Math.min(line.unitPriceCents, priced.priceCents) : priced.priceCents,
    priceSource: priced.source,
    priceLabel: priced.label,
  };
}

/**
 * A line loaded from a valid quote keeps the quoted price when it is lower than today's, as the server does when it
 * turns the quote into a sale. That line is then left alone when the sale is repriced.
 */
export function applyQuotedPrice(line: CounterLine, quotedCents: number, quoteCode: string): CounterLine {
  if (quotedCents >= line.listPriceCents) return line;
  return { ...line, listPriceCents: quotedCents, unitPriceCents: quotedCents, priceSource: "QUOTE", priceLabel: `Proforma ${quoteCode}` };
}

/** Every line again at its best price, as when the cashier changes who the sale is for. */
export function repriceAll(lines: CounterLine[], snapshot: WholesaleSnapshot | null, customerTypeId: string | null): CounterLine[] {
  const pricing = snapshot ? { snapshot, customerTypeId } : null;
  return lines.map((line) => reprice(line, pricing));
}

export function setUnitPrice(lines: CounterLine[], key: string, unitPriceCents: number): CounterLine[] {
  return lines.map((line) => (line.key === key && !line.misc ? { ...line, unitPriceCents: Math.min(unitPriceCents, line.listPriceCents) } : line));
}

/** Keeps the sale correct when a price changed while it was open, and removes a discount made on the old price. */
export function refreshPrices(lines: CounterLine[], items: SaleItem[]): CounterLine[] {
  return lines.map((line) => {
    const fresh = line.misc ? undefined : items.find((item) => item.id === line.item.id);
    const presentation = fresh?.presentations.find((option) => option.id === line.presentationId);
    if (!fresh || !presentation || presentation.priceCents === line.normalPriceCents) return line;
    return {
      ...line,
      item: fresh,
      listPriceCents: presentation.priceCents,
      unitPriceCents: presentation.priceCents,
      normalPriceCents: presentation.priceCents,
      priceSource: "NORMAL",
      priceLabel: null,
    };
  });
}

export function lineTotal(line: CounterLine): number {
  return Math.round((line.unitPriceCents * line.quantity) / ONE);
}

export function saleTotal(lines: CounterLine[]): number {
  return lines.reduce((total, line) => total + lineTotal(line), 0);
}

/** Whether the sale asks for more than what is registered, across every presentation of the product. */
export function exceedsStock(lines: CounterLine[], line: CounterLine): boolean {
  if (line.item.service) return false;
  const requested = lines
    .filter((candidate) => candidate.item.id === line.item.id && candidate.variantId === line.variantId)
    .reduce((total, candidate) => total + (candidate.quantity * candidate.factor) / ONE, 0);
  const available = line.item.variants.find((variant) => variant.id === line.variantId)?.available ?? 0;
  return requested > available;
}

/** Only bills that would really pay this sale. */
export function billsFor(totalCents: number): number[] {
  return BILLS.filter((bill) => bill > totalCents).slice(0, 3);
}

/** "Give me two soles of rice" becomes the matching quantity. */
export function quantityForAmount(amountCents: number, priceCents: number): number {
  return priceCents > 0 ? Math.round((amountCents * ONE) / priceCents) : 0;
}

export function nextPaymentMethod(method: PaymentMethod): PaymentMethod {
  const index = PAYMENT_METHODS.findIndex((option) => option.id === method);
  return PAYMENT_METHODS[(index + 1) % PAYMENT_METHODS.length].id;
}

export interface PaymentChoice {
  method: PaymentMethod;
  tenderedCents: number | null;
  walletConfirmed: boolean;
}

/** Who owes part of this sale and how much they pay right now. */
export interface CreditChoice {
  customerId: string;
  customerName: string;
  balanceCents: number;
  limitCents: number | null;
  paidNowCents: number;
}

/** What is paid now and what stays owed. Paying more than the total is never credit. */
export function creditSplit(totalCents: number, paidNowCents: number): { paidCents: number; creditCents: number } {
  const paidCents = Math.min(Math.max(0, paidNowCents), totalCents);
  return { paidCents, creditCents: totalCents - paidCents };
}

/** Only a warning: the server decides whether the seller's role covers it. */
export function limitWarning(credit: CreditChoice, creditCents: number): string | null {
  const after = credit.balanceCents + creditCents;
  const limit = credit.limitCents ?? 0;
  if (after <= limit) return null;
  const beyond = Math.min(creditCents, after - limit);
  return credit.limitCents === null
    ? `${credit.customerName} no tiene límite de fiado: se necesita permiso para fiar ${formatMoney(beyond)}.`
    : `Pasa el límite de ${credit.customerName} por ${formatMoney(beyond)}. Se necesita permiso para fiarlo.`;
}

export function toSaleInput(
  lines: CounterLine[],
  branchId: string,
  payment: PaymentChoice,
  credit: { customerId: string; amountCents: number } | null = null,
  origin: { customerId?: string | null; quoteId?: string | null } = {},
): SaleInput {
  return {
    branchId,
    customerId: origin.customerId ?? undefined,
    quoteId: origin.quoteId ?? undefined,
    credit: credit && credit.amountCents > 0 ? credit : undefined,
    payment: {
      method: payment.method,
      tenderedCents: payment.method === "CASH" ? (payment.tenderedCents ?? undefined) : undefined,
      walletConfirmed: payment.walletConfirmed,
    },
    lines: lines.map((line) =>
      line.misc
        ? { misc: { name: line.item.name, priceCents: line.listPriceCents }, quantity: line.quantity }
        : {
            productId: line.item.id,
            variantId: line.variantId,
            presentationId: line.presentationId,
            quantity: line.quantity,
            seenPriceCents: line.listPriceCents,
            unitPriceCents: line.unitPriceCents === line.listPriceCents ? undefined : line.unitPriceCents,
            serials: line.serial ? [line.serial] : undefined,
            prescriptionVerified: line.prescriptionVerified,
            attendedBy: line.attendedBy ?? undefined,
          },
    ),
  };
}

export function methodLabel(method: PaymentMethod): string {
  return PAYMENT_METHODS.find((option) => option.id === method)?.label ?? method;
}

/** Plain text of the ticket for WhatsApp or any app the person chooses. */
export function ticketText(sale: Sale, tradeName: string): string {
  const rows = sale.lines.map((line) => `${line.quantity / ONE} x ${line.productName} (${line.presentationName}): ${formatMoney(line.totalCents)}`);
  const credit = sale.credit
    ? [
        `Pagado: ${formatMoney(sale.payment.amountCents)}`,
        `Fiado: ${formatMoney(sale.credit.amountCents)}`,
        `Saldo de ${sale.credit.customerName}: ${formatMoney(sale.credit.balanceAfterCents)}`,
      ]
    : [`Pago: ${methodLabel(sale.payment.method)}`];
  const receipt = sale.receipt;
  const title = receipt ? `${receipt.kind === "INVOICE" ? "FACTURA" : receipt.kind === "RECEIPT" ? "BOLETA" : "NOTA DE CRÉDITO"} ELECTRÓNICA ${receipt.series}-${receipt.number}` : `CONTROL INTERNO ${sale.code}`;
  return [
    tradeName,
    ...(receipt ? [`RUC ${receipt.issuerRuc}`] : []),
    title,
    "",
    ...rows,
    "",
    `Total: ${formatMoney(sale.totalCents)}`,
    ...credit,
    "",
    receipt ? "Representación impresa del comprobante electrónico. Consúltalo en sunat.gob.pe." : "No es comprobante de pago.",
  ].join("\n");
}

export function parseDraft(stored: string | null): CounterLine[] {
  if (!stored) return [];
  try {
    const lines = JSON.parse(stored) as CounterLine[];
    if (!Array.isArray(lines) || !lines.every((line) => typeof line.key === "string" && line.quantity > 0 && line.item?.id)) return [];
    // A draft kept before wholesale prices existed has its normal price as the list price.
    return lines.map((line) => ({
      ...line,
      normalPriceCents: line.normalPriceCents ?? line.listPriceCents,
      priceSource: line.priceSource ?? "NORMAL",
      priceLabel: line.priceLabel ?? null,
    }));
  } catch {
    return [];
  }
}

/**
 * The ticket of a sale kept on the device while there is no internet. It looks like any other ticket so it can be printed
 * or shared at once; its code is the device reference, and the real number comes when the server takes it.
 */
export function provisionalSale(lines: CounterLine[], branchId: string, payment: PaymentChoice, ref: string, soldAt: string): Sale {
  const totalCents = saleTotal(lines);
  const subtotalCents = lines.reduce((sum, line) => sum + Math.round((line.listPriceCents * line.quantity) / ONE), 0);
  const tendered = payment.method === "CASH" ? (payment.tenderedCents ?? totalCents) : null;
  return {
    id: ref,
    number: 0,
    code: ref,
    offlineRef: ref,
    priceChanged: false,
    soldAt,
    branchId,
    soldBy: "",
    soldByName: "",
    subtotalCents,
    discountCents: subtotalCents - totalCents,
    totalCents,
    payment: {
      method: payment.method,
      amountCents: totalCents,
      tenderedCents: tendered ?? undefined,
      changeCents: tendered === null ? 0 : Math.max(0, tendered - totalCents),
      walletConfirmed: payment.method !== "YAPE" && payment.method !== "PLIN",
    },
    lines: lines.map((line) => ({
      id: line.key,
      productId: line.item.id,
      productName: line.item.name,
      variantName: line.variantName ?? "",
      presentationName: line.presentationName,
      quantity: line.quantity,
      listPriceCents: line.listPriceCents,
      unitPriceCents: line.unitPriceCents,
      totalCents: lineTotal(line),
      serials: line.serial ? [line.serial] : [],
      shortageQuantity: 0,
      unregistered: Boolean(line.misc),
      attendedBy: line.attendedBy ?? "",
      attendedByName: "",
      normalPriceCents: line.normalPriceCents,
      priceSource: line.priceSource,
    })),
    credit: null as unknown as Sale["credit"],
    // A sale kept on the device has no electronic receipt yet: it is issued when the server takes the sale.
    receipt: null as unknown as Sale["receipt"],
    voided: false,
    returnedCents: 0,
    returns: [],
  } as Sale;
}
