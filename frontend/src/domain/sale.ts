/**
 * Sale rules for the counter prototype.
 * Money is always stored in integer cents and stock in thousandths of a base
 * unit, so fractions such as 1/4 kg never accumulate rounding errors.
 */

export const BASE_UNIT = 1000;

export type ItemKind = "product" | "service" | "combo";

export interface SaleOption {
  id: string;
  label: string;
  /** Thousandths of the base unit consumed by one sale of this option. */
  factor: number;
  priceCents: number;
  costCents: number;
}

export interface ItemVariant {
  id: string;
  label: string;
}

export interface Attendant {
  id: string;
  name: string;
}

export interface ComboComponent {
  itemId: string;
  quantity: number;
}

export interface CatalogItem {
  id: string;
  name: string;
  line: string;
  kind: ItemKind;
  priceCents: number;
  costCents: number;
  keywords?: string;
  unitLabel?: string;
  frequent?: boolean;
  options?: SaleOption[];
  variants?: ItemVariant[];
  variantLabel?: string;
  serials?: string[];
  warrantyMonths?: number;
  attendants?: Attendant[];
  commissionPercent?: number;
  components?: ComboComponent[];
  expiryLabel?: string;
  expiringSoon?: boolean;
  requiresPrescription?: boolean;
  compatibility?: string;
}

export interface Selection {
  optionId?: string;
  variantId?: string;
  serial?: string;
  attendantId?: string;
}

export interface SaleLine {
  lineId: string;
  itemId: string;
  name: string;
  detail: string;
  quantity: number;
  unitPriceCents: number;
  unitCostCents: number;
  unitCommissionCents: number;
  selection: Selection;
}

export interface Inventory {
  stock: Record<string, number>;
  serials: Record<string, string[]>;
}

export interface Customer {
  id: string;
  firstNames: string;
  paternalSurname: string;
  maternalSurname: string;
  phone: string;
  balanceCents: number;
  creditLimitCents: number;
}

export type Payment =
  | { method: "cash"; tenderedCents: number }
  | { method: "yape" }
  | { method: "plin" }
  | { method: "credit"; customerId: string };

export type PaymentMethod = Payment["method"];

export interface CompletedSale {
  id: string;
  lines: SaleLine[];
  totalCents: number;
  profitCents: number;
  payment: Payment;
  changeCents: number;
  soldAt: string;
}

export type SaleRejection =
  | "out_of_stock"
  | "serial_taken"
  | "empty_sale"
  | "insufficient_cash"
  | "credit_limit"
  | "unknown_customer";

export type LinesResult = { ok: true; lines: SaleLine[] } | { ok: false; reason: SaleRejection };

export function formatMoney(cents: number): string {
  const sign = cents < 0 ? "-" : "";
  const absolute = Math.abs(cents);
  const soles = Math.floor(absolute / 100)
    .toString()
    .replace(/\B(?=(\d{3})+(?!\d))/g, ",");
  const fraction = (absolute % 100).toString().padStart(2, "0");
  return `${sign}S/ ${soles}.${fraction}`;
}

/** Display size that keeps long amounts on one line in narrow panels. */
export function heroAmountClass(cents: number): string {
  const length = formatMoney(cents).length;
  if (length <= 8) return "text-7xl";
  if (length <= 10) return "text-6xl";
  return "text-5xl";
}

export function formatQuantity(thousandths: number, unitLabel = "und."): string {
  const value = thousandths / BASE_UNIT;
  const text = Number.isInteger(value) ? value.toString() : value.toFixed(2).replace(/0$/, "");
  return `${text} ${unitLabel}`;
}

export function customerFullName(customer: Customer): string {
  return `${customer.firstNames} ${customer.paternalSurname} ${customer.maternalSurname}`;
}

export function changeDue(totalCents: number, tenderedCents: number): number {
  return tenderedCents - totalCents;
}

function stockKey(item: CatalogItem, selection: Selection): string {
  return item.variants && selection.variantId ? `${item.id}:${selection.variantId}` : item.id;
}

function consumptionOf(item: CatalogItem, selection: Selection): { key: string; amount: number }[] {
  if (item.kind === "service") return [];
  if (item.kind === "combo") {
    return (item.components ?? []).map((part) => ({ key: part.itemId, amount: part.quantity }));
  }
  const option = item.options?.find((candidate) => candidate.id === selection.optionId);
  return [{ key: stockKey(item, selection), amount: option?.factor ?? BASE_UNIT }];
}

function reservedStock(key: string, lines: SaleLine[], catalog: CatalogItem[]): number {
  return lines.reduce((total, line) => {
    const item = catalog.find((candidate) => candidate.id === line.itemId);
    if (!item) return total;
    const used = consumptionOf(item, line.selection)
      .filter((entry) => entry.key === key)
      .reduce((sum, entry) => sum + entry.amount, 0);
    return total + used * line.quantity;
  }, 0);
}

function remaining(key: string, lines: SaleLine[], inventory: Inventory, catalog: CatalogItem[]): number {
  const stock = inventory.stock[key];
  if (stock === undefined) return Number.POSITIVE_INFINITY;
  return stock - reservedStock(key, lines, catalog);
}

/** Stock still sellable for an item, after what is already in the current sale. */
export function availableStock(
  item: CatalogItem,
  selection: Selection,
  lines: SaleLine[],
  inventory: Inventory,
  catalog: CatalogItem[],
): number {
  if (item.kind === "service") return Number.POSITIVE_INFINITY;
  if (item.kind === "combo") {
    const sellable = (item.components ?? []).map(
      (part) => Math.floor(remaining(part.itemId, lines, inventory, catalog) / part.quantity) * BASE_UNIT,
    );
    return sellable.length > 0 ? Math.min(...sellable) : Number.POSITIVE_INFINITY;
  }
  if (item.variants && !selection.variantId) {
    return item.variants.reduce(
      (total, variant) => total + remaining(`${item.id}:${variant.id}`, lines, inventory, catalog),
      0,
    );
  }
  return remaining(stockKey(item, selection), lines, inventory, catalog);
}

function hasStockFor(
  item: CatalogItem,
  selection: Selection,
  lines: SaleLine[],
  inventory: Inventory,
  catalog: CatalogItem[],
): boolean {
  return consumptionOf(item, selection).every(
    (entry) => remaining(entry.key, lines, inventory, catalog) >= entry.amount,
  );
}

function describeSelection(item: CatalogItem, selection: Selection): string {
  const parts = [
    item.options?.find((option) => option.id === selection.optionId)?.label,
    item.variants?.find((variant) => variant.id === selection.variantId)?.label,
    selection.serial ? `Serie ${selection.serial}` : undefined,
    item.attendants?.find((attendant) => attendant.id === selection.attendantId)?.name,
  ];
  return parts.filter(Boolean).join(" · ");
}

export function addToSale(
  lines: SaleLine[],
  item: CatalogItem,
  selection: Selection,
  inventory: Inventory,
  catalog: CatalogItem[],
): LinesResult {
  const lineId = [
    item.id,
    selection.optionId,
    selection.variantId,
    selection.attendantId,
    selection.serial,
  ].join("|");

  if (selection.serial) {
    const free = inventory.serials[item.id] ?? [];
    const taken = lines.some((line) => line.lineId === lineId);
    if (taken || !free.includes(selection.serial)) return { ok: false, reason: "serial_taken" };
  }
  if (!hasStockFor(item, selection, lines, inventory, catalog)) {
    return { ok: false, reason: "out_of_stock" };
  }

  const existing = lines.find((line) => line.lineId === lineId);
  if (existing) {
    return {
      ok: true,
      lines: lines.map((line) => (line.lineId === lineId ? { ...line, quantity: line.quantity + 1 } : line)),
    };
  }

  const option = item.options?.find((candidate) => candidate.id === selection.optionId);
  const unitPriceCents = option?.priceCents ?? item.priceCents;
  return {
    ok: true,
    lines: [
      ...lines,
      {
        lineId,
        itemId: item.id,
        name: item.name,
        detail: describeSelection(item, selection),
        quantity: 1,
        unitPriceCents,
        unitCostCents: option?.costCents ?? item.costCents,
        unitCommissionCents: Math.round((unitPriceCents * (item.commissionPercent ?? 0)) / 100),
        selection,
      },
    ],
  };
}

export function changeQuantity(
  lines: SaleLine[],
  lineId: string,
  delta: number,
  inventory: Inventory,
  catalog: CatalogItem[],
): LinesResult {
  const line = lines.find((candidate) => candidate.lineId === lineId);
  const item = catalog.find((candidate) => candidate.id === line?.itemId);
  if (!line || !item) return { ok: true, lines };

  const quantity = line.quantity + delta;
  if (quantity <= 0) return { ok: true, lines: lines.filter((candidate) => candidate.lineId !== lineId) };
  if (delta > 0 && (line.selection.serial || !hasStockFor(item, line.selection, lines, inventory, catalog))) {
    return { ok: false, reason: "out_of_stock" };
  }
  return {
    ok: true,
    lines: lines.map((candidate) => (candidate.lineId === lineId ? { ...candidate, quantity } : candidate)),
  };
}

export function saleTotal(lines: SaleLine[]): number {
  return lines.reduce((total, line) => total + line.unitPriceCents * line.quantity, 0);
}

export function saleProfit(lines: SaleLine[]): number {
  return lines.reduce(
    (total, line) =>
      total + (line.unitPriceCents - line.unitCostCents - line.unitCommissionCents) * line.quantity,
    0,
  );
}

export interface CommitInput {
  lines: SaleLine[];
  inventory: Inventory;
  catalog: CatalogItem[];
  customers: Customer[];
  payment: Payment;
  saleId: string;
  soldAt: string;
}

export type CommitResult =
  | { ok: true; sale: CompletedSale; inventory: Inventory; customers: Customer[] }
  | { ok: false; reason: SaleRejection };

export function commitSale(input: CommitInput): CommitResult {
  const { lines, inventory, catalog, customers, payment, saleId, soldAt } = input;
  if (lines.length === 0) return { ok: false, reason: "empty_sale" };

  const totalCents = saleTotal(lines);
  if (payment.method === "cash" && payment.tenderedCents < totalCents) {
    return { ok: false, reason: "insufficient_cash" };
  }

  let nextCustomers = customers;
  if (payment.method === "credit") {
    const customer = customers.find((candidate) => candidate.id === payment.customerId);
    if (!customer) return { ok: false, reason: "unknown_customer" };
    if (customer.balanceCents + totalCents > customer.creditLimitCents) {
      return { ok: false, reason: "credit_limit" };
    }
    nextCustomers = customers.map((candidate) =>
      candidate.id === customer.id ? { ...candidate, balanceCents: candidate.balanceCents + totalCents } : candidate,
    );
  }

  const stock = { ...inventory.stock };
  const serials = { ...inventory.serials };
  for (const line of lines) {
    const item = catalog.find((candidate) => candidate.id === line.itemId);
    if (!item) continue;
    for (const entry of consumptionOf(item, line.selection)) {
      if (stock[entry.key] === undefined) continue;
      stock[entry.key] -= entry.amount * line.quantity;
      if (stock[entry.key] < 0) return { ok: false, reason: "out_of_stock" };
    }
    if (line.selection.serial) {
      serials[item.id] = (serials[item.id] ?? []).filter((serial) => serial !== line.selection.serial);
    }
  }

  return {
    ok: true,
    inventory: { stock, serials },
    customers: nextCustomers,
    sale: {
      id: saleId,
      lines,
      totalCents,
      profitCents: saleProfit(lines),
      payment,
      changeCents: payment.method === "cash" ? changeDue(totalCents, payment.tenderedCents) : 0,
      soldAt,
    },
  };
}

export interface DaySummary {
  count: number;
  soldCents: number;
  collectedCents: number;
  profitCents: number;
  byMethod: Record<PaymentMethod, number>;
}

export function daySummary(sales: CompletedSale[]): DaySummary {
  const byMethod: Record<PaymentMethod, number> = { cash: 0, yape: 0, plin: 0, credit: 0 };
  for (const sale of sales) byMethod[sale.payment.method] += sale.totalCents;
  const soldCents = sales.reduce((total, sale) => total + sale.totalCents, 0);
  return {
    count: sales.length,
    soldCents,
    collectedCents: soldCents - byMethod.credit,
    profitCents: sales.reduce((total, sale) => total + sale.profitCents, 0),
    byMethod,
  };
}

function normalize(text: string): string {
  return text
    .normalize("NFD")
    .replace(/[̀-ͯ]/g, "")
    .toLowerCase()
    .trim();
}

export function searchItems(catalog: CatalogItem[], query: string): CatalogItem[] {
  const needle = normalize(query);
  if (!needle) return catalog;
  const words = needle.split(/\s+/);

  const rank = (item: CatalogItem) => {
    const name = normalize(item.name);
    if (name.startsWith(needle)) return 0;
    return name.split(/\s+/).some((word) => word.startsWith(words[0])) ? 1 : 2;
  };

  return catalog
    .filter((item) => {
      const haystack = normalize(`${item.name} ${item.line} ${item.keywords ?? ""}`);
      return words.every((word) => haystack.includes(word));
    })
    .map((item, index) => ({ item, index, score: rank(item) }))
    .sort((a, b) => a.score - b.score || a.index - b.index)
    .map((entry) => entry.item);
}

/** Whether tapping an item needs a choice before it can enter the sale. */
export function needsChoice(item: CatalogItem): boolean {
  return Boolean(
    (item.options && item.options.length > 1) ||
      item.variants?.length ||
      item.serials?.length ||
      (item.attendants && item.attendants.length > 1),
  );
}

/** Default selection for items that can be sold with a single tap. */
export function defaultSelection(item: CatalogItem): Selection {
  return {
    optionId: item.options?.length === 1 ? item.options[0].id : undefined,
    attendantId: item.attendants?.length === 1 ? item.attendants[0].id : undefined,
  };
}
