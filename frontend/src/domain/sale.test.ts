import { describe, expect, it } from "vitest";
import {
  addToSale,
  availableStock,
  changeDue,
  changeQuantity,
  commitSale,
  daySummary,
  formatMoney,
  saleProfit,
  saleTotal,
  searchItems,
  type CatalogItem,
  type Customer,
  type Inventory,
} from "./sale";

const UNIT = 1000;

const rice: CatalogItem = {
  id: "rice",
  name: "Arroz extra",
  line: "Abarrotes",
  kind: "product",
  priceCents: 420,
  costCents: 350,
  options: [
    { id: "kg", label: "1 kg", factor: UNIT, priceCents: 420, costCents: 350 },
    { id: "quarter", label: "1/4 kg", factor: 250, priceCents: 120, costCents: 88 },
  ],
};

const pill: CatalogItem = {
  id: "pill",
  name: "Paracetamol 500 mg",
  line: "Farmacia",
  kind: "product",
  priceCents: 50,
  costCents: 20,
  options: [
    { id: "pill", label: "Pastilla", factor: UNIT, priceCents: 50, costCents: 20 },
    { id: "blister", label: "Blíster x10", factor: 10 * UNIT, priceCents: 400, costCents: 200 },
  ],
};

const shirt: CatalogItem = {
  id: "shirt",
  name: "Polo de algodón",
  line: "Ropa",
  kind: "product",
  priceCents: 2500,
  costCents: 1400,
  variants: [
    { id: "m", label: "M" },
    { id: "l", label: "L" },
  ],
};

const phone: CatalogItem = {
  id: "phone",
  name: "Celular A15",
  line: "Tecnología",
  kind: "product",
  priceCents: 59900,
  costCents: 48000,
  serials: ["111", "222"],
};

const haircut: CatalogItem = {
  id: "cut",
  name: "Corte clásico",
  line: "Servicios",
  kind: "service",
  priceCents: 1500,
  costCents: 100,
  commissionPercent: 40,
  attendants: [{ id: "a1", name: "Marco" }],
};

const wax: CatalogItem = {
  id: "wax",
  name: "Cera para cabello",
  line: "Productos",
  kind: "product",
  priceCents: 1200,
  costCents: 700,
};

const combo: CatalogItem = {
  id: "combo",
  name: "Corte + cera",
  line: "Combos",
  kind: "combo",
  priceCents: 2400,
  costCents: 800,
  commissionPercent: 25,
  attendants: [{ id: "a1", name: "Marco" }],
  components: [{ itemId: "wax", quantity: UNIT }],
};

const catalog = [rice, pill, shirt, phone, haircut, wax, combo];

const inventory: Inventory = {
  stock: {
    rice: 2 * UNIT,
    pill: 25 * UNIT,
    "shirt:m": 1 * UNIT,
    "shirt:l": 3 * UNIT,
    phone: 2 * UNIT,
    wax: 2 * UNIT,
  },
  serials: { phone: ["111", "222"] },
};

const added = (result: ReturnType<typeof addToSale>) => {
  if (!result.ok) throw new Error(result.reason);
  return result.lines;
};

describe("money", () => {
  it("formats cents as soles", () => {
    expect(formatMoney(123450)).toBe("S/ 1,234.50");
    expect(formatMoney(5)).toBe("S/ 0.05");
  });

  it("calculates change without losing cents", () => {
    expect(changeDue(1870, 2000)).toBe(130);
    expect(changeDue(1870, 1000)).toBe(-870);
  });
});

describe("adding to a sale", () => {
  it("merges the same product and option into one line", () => {
    let lines = added(addToSale([], rice, { optionId: "quarter" }, inventory, catalog));
    lines = added(addToSale(lines, rice, { optionId: "quarter" }, inventory, catalog));
    expect(lines).toHaveLength(1);
    expect(lines[0].quantity).toBe(2);
    expect(saleTotal(lines)).toBe(240);
  });

  it("keeps different presentations in separate lines", () => {
    let lines = added(addToSale([], pill, { optionId: "pill" }, inventory, catalog));
    lines = added(addToSale(lines, pill, { optionId: "blister" }, inventory, catalog));
    expect(lines).toHaveLength(2);
    expect(saleTotal(lines)).toBe(450);
  });

  it("counts every presentation against the same stock", () => {
    let lines = added(addToSale([], pill, { optionId: "blister" }, inventory, catalog));
    lines = added(addToSale(lines, pill, { optionId: "blister" }, inventory, catalog));
    expect(availableStock(pill, {}, lines, inventory, catalog)).toBe(5 * UNIT);
    const third = addToSale(lines, pill, { optionId: "blister" }, inventory, catalog);
    expect(third).toEqual({ ok: false, reason: "out_of_stock" });
  });

  it("sells fractions from bulk stock", () => {
    let lines = added(addToSale([], rice, { optionId: "kg" }, inventory, catalog));
    lines = added(addToSale(lines, rice, { optionId: "quarter" }, inventory, catalog));
    expect(availableStock(rice, {}, lines, inventory, catalog)).toBe(750);
  });

  it("tracks stock per size", () => {
    const lines = added(addToSale([], shirt, { variantId: "m" }, inventory, catalog));
    const second = addToSale(lines, shirt, { variantId: "m" }, inventory, catalog);
    expect(second).toEqual({ ok: false, reason: "out_of_stock" });
    expect(addToSale(lines, shirt, { variantId: "l" }, inventory, catalog).ok).toBe(true);
  });

  it("does not sell the same serial number twice", () => {
    const lines = added(addToSale([], phone, { serial: "111" }, inventory, catalog));
    const again = addToSale(lines, phone, { serial: "111" }, inventory, catalog);
    expect(again).toEqual({ ok: false, reason: "serial_taken" });
    expect(added(addToSale(lines, phone, { serial: "222" }, inventory, catalog))).toHaveLength(2);
  });

  it("does not limit services by stock", () => {
    let lines: ReturnType<typeof added> = [];
    for (let i = 0; i < 50; i += 1) {
      lines = added(addToSale(lines, haircut, { attendantId: "a1" }, inventory, catalog));
    }
    expect(lines[0].quantity).toBe(50);
  });

  it("limits a combo by the stock of its components", () => {
    let lines = added(addToSale([], combo, { attendantId: "a1" }, inventory, catalog));
    lines = added(addToSale(lines, combo, { attendantId: "a1" }, inventory, catalog));
    const third = addToSale(lines, combo, { attendantId: "a1" }, inventory, catalog);
    expect(third).toEqual({ ok: false, reason: "out_of_stock" });
  });
});

describe("changing quantities", () => {
  it("removes the line at zero", () => {
    const lines = added(addToSale([], wax, {}, inventory, catalog));
    const result = changeQuantity(lines, lines[0].lineId, -1, inventory, catalog);
    expect(result).toEqual({ ok: true, lines: [] });
  });

  it("rejects quantities above the stock", () => {
    let lines = added(addToSale([], wax, {}, inventory, catalog));
    lines = (changeQuantity(lines, lines[0].lineId, 1, inventory, catalog) as { lines: typeof lines }).lines;
    const result = changeQuantity(lines, lines[0].lineId, 1, inventory, catalog);
    expect(result).toEqual({ ok: false, reason: "out_of_stock" });
  });
});

describe("profit", () => {
  it("subtracts cost and commission in a mixed sale", () => {
    let lines = added(addToSale([], haircut, { attendantId: "a1" }, inventory, catalog));
    lines = added(addToSale(lines, wax, {}, inventory, catalog));
    expect(saleTotal(lines)).toBe(2700);
    // 15.00 - 1.00 cost - 6.00 commission + 12.00 - 7.00 cost
    expect(saleProfit(lines)).toBe(1300);
  });
});

describe("committing a sale", () => {
  const customer: Customer = {
    id: "c1",
    firstNames: "Ana",
    paternalSurname: "Quispe",
    maternalSurname: "Rojas",
    phone: "900000001",
    balanceCents: 1000,
    creditLimitCents: 5000,
  };

  it("discounts stock, including combo components and serials", () => {
    let lines = added(addToSale([], combo, { attendantId: "a1" }, inventory, catalog));
    lines = added(addToSale(lines, phone, { serial: "111" }, inventory, catalog));
    const result = commitSale({
      lines,
      inventory,
      catalog,
      customers: [customer],
      payment: { method: "yape" },
      saleId: "s1",
      soldAt: "2026-11-18T10:00:00.000Z",
    });
    if (!result.ok) throw new Error(result.reason);
    expect(result.inventory.stock.wax).toBe(1 * UNIT);
    expect(result.inventory.stock.phone).toBe(1 * UNIT);
    expect(result.inventory.serials.phone).toEqual(["222"]);
    expect(inventory.stock.wax).toBe(2 * UNIT);
  });

  it("requires enough cash", () => {
    const lines = added(addToSale([], wax, {}, inventory, catalog));
    const result = commitSale({
      lines,
      inventory,
      catalog,
      customers: [],
      payment: { method: "cash", tenderedCents: 1000 },
      saleId: "s2",
      soldAt: "2026-11-18T10:00:00.000Z",
    });
    expect(result).toEqual({ ok: false, reason: "insufficient_cash" });
  });

  it("adds credit sales to the customer's balance", () => {
    const lines = added(addToSale([], wax, {}, inventory, catalog));
    const result = commitSale({
      lines,
      inventory,
      catalog,
      customers: [customer],
      payment: { method: "credit", customerId: "c1" },
      saleId: "s3",
      soldAt: "2026-11-18T10:00:00.000Z",
    });
    if (!result.ok) throw new Error(result.reason);
    expect(result.customers[0].balanceCents).toBe(2200);
  });

  it("rejects credit above the customer's limit", () => {
    const lines = added(addToSale([], wax, {}, inventory, catalog));
    const result = commitSale({
      lines,
      inventory,
      catalog,
      customers: [{ ...customer, balanceCents: 4500 }],
      payment: { method: "credit", customerId: "c1" },
      saleId: "s4",
      soldAt: "2026-11-18T10:00:00.000Z",
    });
    expect(result).toEqual({ ok: false, reason: "credit_limit" });
  });

  it("rejects an empty sale", () => {
    const result = commitSale({
      lines: [],
      inventory,
      catalog,
      customers: [],
      payment: { method: "yape" },
      saleId: "s5",
      soldAt: "2026-11-18T10:00:00.000Z",
    });
    expect(result).toEqual({ ok: false, reason: "empty_sale" });
  });
});

describe("day summary", () => {
  it("groups income by payment method and separates credit", () => {
    const lines = added(addToSale([], wax, {}, inventory, catalog));
    const base = { lines, totalCents: 1200, profitCents: 500, soldAt: "2026-11-18T10:00:00.000Z" };
    const summary = daySummary([
      { ...base, id: "1", payment: { method: "cash", tenderedCents: 2000 }, changeCents: 800 },
      { ...base, id: "2", payment: { method: "yape" }, changeCents: 0 },
      { ...base, id: "3", payment: { method: "credit", customerId: "c1" }, changeCents: 0 },
    ]);
    expect(summary.count).toBe(3);
    expect(summary.soldCents).toBe(3600);
    expect(summary.collectedCents).toBe(2400);
    expect(summary.byMethod.cash).toBe(1200);
    expect(summary.byMethod.credit).toBe(1200);
    expect(summary.profitCents).toBe(1500);
  });
});

describe("search", () => {
  it("ignores accents and case", () => {
    expect(searchItems(catalog, "BLISTER").map((i) => i.id)).toEqual([]);
    expect(searchItems(catalog, "paracetamol").map((i) => i.id)).toEqual(["pill"]);
    expect(searchItems(catalog, "tecnologia").map((i) => i.id)).toEqual(["phone"]);
  });

  it("matches every word in any order", () => {
    expect(searchItems(catalog, "algodon polo").map((i) => i.id)).toEqual(["shirt"]);
  });

  it("puts names that start with the query first", () => {
    const ids = searchItems(catalog, "cor").map((i) => i.id);
    expect(ids[0]).toBe("cut");
    expect(ids).toContain("combo");
  });

  it("returns everything for an empty query", () => {
    expect(searchItems(catalog, "  ")).toHaveLength(catalog.length);
  });
});
