import { describe, expect, it } from "vitest";
import {
  addLine,
  applyQuotedPrice,
  availabilityLabel,
  billsFor,
  buildLine,
  buildMiscLine,
  changeQuantity,
  creditSplit,
  exceedsStock,
  formatQuantity,
  isSellableMisc,
  limitWarning,
  lineTotal,
  needsChoice,
  nextPaymentMethod,
  parseDraft,
  provisionalSale,
  quantityForAmount,
  refreshPrices,
  repriceAll,
  saleTotal,
  sellVerdict,
  setUnitPrice,
  ticketText,
  toSaleInput,
} from "./counter";
import { formatMoney, parseMoney } from "./money";
import type { Sale, SaleItem } from "@/lib/api";

function item(overrides: Partial<SaleItem> = {}): SaleItem {
  return {
    variantAxes: [],
    id: "p1",
    service: false,
    name: "Aspirina",
    brand: "",
    lineName: "",
    unit: "UNIT",
    tracking: "NONE",
    requiresPrescription: false,
    warrantyMonths: 0,
    compatibility: "",
    availability: "AVAILABLE",
    available: 30000,
    nearestExpiry: "",
    alternatives: [],
    variants: [{ id: "v1", name: "Única", barcode: "", available: 30000, serials: [], values: [] }],
    presentations: [
      { id: "pill", name: "Pastilla", factor: 1000, priceCents: 100, barcode: "" },
      { id: "blister", name: "Blíster", factor: 10000, priceCents: 800, barcode: "" },
    ],
    ...overrides,
  };
}

describe("what can be sold", () => {
  it("sells what is available and services without asking", () => {
    expect(sellVerdict(item(), false).sellable).toBe(true);
    expect(sellVerdict(item({ availability: "SERVICE" }), false).sellable).toBe(true);
  });

  it("never sells a controlled medicine, whatever its stock", () => {
    const verdict = sellVerdict(item({ availability: "BLOCKED", requiresPrescription: true }), true);
    expect(verdict.sellable).toBe(false);
    expect(availabilityLabel(item({ availability: "BLOCKED" }))).toBe("Controlado: venta bloqueada");
  });

  it("never sells expired products", () => {
    expect(sellVerdict(item({ availability: "EXPIRED" }), true).sellable).toBe(false);
  });

  it("warns or blocks a plain product without stock according to the owner", () => {
    expect(sellVerdict(item({ availability: "OUT_OF_STOCK" }), true)).toMatchObject({ sellable: true, warning: expect.any(String) });
    expect(sellVerdict(item({ availability: "OUT_OF_STOCK" }), false).sellable).toBe(false);
  });

  it("always needs real stock for lots and serials", () => {
    expect(sellVerdict(item({ availability: "NEVER_STOCKED", tracking: "LOT" }), true).sellable).toBe(false);
    expect(sellVerdict(item({ availability: "OUT_OF_STOCK", tracking: "SERIAL" }), true).sellable).toBe(false);
  });

  it("asks only when the product needs an answer", () => {
    expect(needsChoice(item())).toBe(false);
    expect(needsChoice(item({ unit: "KILOGRAM" }))).toBe(true);
    expect(needsChoice(item({ tracking: "SERIAL" }))).toBe(true);
    expect(needsChoice(item({ requiresPrescription: true }))).toBe(true);
  });
});

describe("the sale in progress", () => {
  it("joins the same product and keeps presentations apart", () => {
    let lines = addLine([], buildLine(item()));
    lines = addLine(lines, buildLine(item()));
    lines = addLine(lines, buildLine(item(), { presentationId: "blister" }));
    expect(lines).toHaveLength(2);
    expect(lines[0].quantity).toBe(2000);
    expect(saleTotal(lines)).toBe(1000);
  });

  it("uses the saved price of each presentation", () => {
    expect(lineTotal(buildLine(item(), { presentationId: "blister" }))).toBe(800);
  });

  it("rounds a fraction to the nearest cent", () => {
    const rice = buildLine(item({ unit: "KILOGRAM", presentations: [{ id: "kg", name: "Kilo", factor: 1000, priceCents: 350, barcode: "" }] }), { quantity: 250 });
    expect(lineTotal(rice)).toBe(88);
  });

  it("removes a line that reaches zero and moves weight by quarters", () => {
    const pill = buildLine(item());
    expect(changeQuantity([pill], pill.key, -1)).toEqual([]);
    const rice = buildLine(item({ unit: "KILOGRAM" }));
    expect(changeQuantity([rice], rice.key, -1)[0].quantity).toBe(750);
  });

  it("never repeats a serial unit", () => {
    const phone = buildLine(item({ tracking: "SERIAL" }), { serial: "IMEI-1" });
    expect(addLine([phone], phone)).toHaveLength(1);
    expect(changeQuantity([phone], phone.key, 1)[0].quantity).toBe(1000);
  });

  it("cannot raise a price above the list", () => {
    const pill = buildLine(item());
    expect(setUnitPrice([pill], pill.key, 999)[0].unitPriceCents).toBe(100);
    expect(setUnitPrice([pill], pill.key, 90)[0].unitPriceCents).toBe(90);
  });

  it("takes the new price and drops a discount made on the old one", () => {
    const pill = setUnitPrice([buildLine(item())], "p1|v1|pill|", 90);
    const changed = item({ presentations: [{ id: "pill", name: "Pastilla", factor: 1000, priceCents: 120, barcode: "" }] });
    expect(refreshPrices(pill, [changed])[0]).toMatchObject({ listPriceCents: 120, unitPriceCents: 120 });
    expect(refreshPrices(pill, [])[0].unitPriceCents).toBe(90);
  });

  it("notices when presentations together exceed the stock", () => {
    const low = item({ variants: [{ id: "v1", name: "Única", barcode: "", available: 12000, serials: [], values: [] }] });
    const lines = [buildLine(low, { quantity: 3000 }), buildLine(low, { presentationId: "blister" })];
    expect(exceedsStock(lines, lines[0])).toBe(true);
    expect(exceedsStock([lines[0]], lines[0])).toBe(false);
    expect(exceedsStock([buildLine(item({ service: true }))], buildLine(item({ service: true })))).toBe(false);
  });
});

describe("charging", () => {
  it("offers only bills that pay the sale", () => {
    expect(billsFor(1850)).toEqual([2000, 5000, 10000]);
    expect(billsFor(30000)).toEqual([]);
  });

  it("turns an amount of money into a quantity", () => {
    expect(quantityForAmount(200, 400)).toBe(500);
    expect(quantityForAmount(200, 0)).toBe(0);
  });

  it("moves through every payment method", () => {
    expect(nextPaymentMethod("CASH")).toBe("YAPE");
    expect(nextPaymentMethod("CARD")).toBe("CASH");
  });

  it("sends a discount only when there is one", () => {
    const lines = setUnitPrice([buildLine(item()), buildLine(item(), { presentationId: "blister" })], "p1|v1|pill|", 90);
    const input = toSaleInput(lines, "b1", { method: "CASH", tenderedCents: 2000, walletConfirmed: false });
    expect(input.lines[0].unitPriceCents).toBe(90);
    expect(input.lines[1].unitPriceCents).toBeUndefined();
    expect(input.payment.tenderedCents).toBe(2000);
  });

  it("does not send cash received with a wallet payment", () => {
    const input = toSaleInput([buildLine(item())], "b1", { method: "YAPE", tenderedCents: 2000, walletConfirmed: true });
    expect(input.payment).toMatchObject({ method: "YAPE", walletConfirmed: true });
    expect(input.payment.tenderedCents).toBeUndefined();
  });
});

describe("misc items", () => {
  it("joins the same name and price, whatever the spaces or capitals", () => {
    const lines = addLine([buildMiscLine("Pelota chica", 350)], buildMiscLine("  pelota   CHICA ", 350));
    expect(lines).toHaveLength(1);
    expect(lines[0].quantity).toBe(2000);
    expect(lines[0].item.name).toBe("Pelota chica");
    expect(addLine(lines, buildMiscLine("Pelota chica", 400))).toHaveLength(2);
  });

  it("never mixes with a registered product and never warns about stock", () => {
    const misc = buildMiscLine("Aspirina", 100);
    const lines = addLine([buildLine(item())], misc);
    expect(lines).toHaveLength(2);
    expect(exceedsStock(lines, misc)).toBe(false);
    expect(refreshPrices([misc], [item()])[0]).toEqual(misc);
    expect(setUnitPrice([misc], misc.key, 50)[0].unitPriceCents).toBe(100);
  });

  it("sends only the name, the price and whole units", () => {
    const lines = changeQuantity([buildMiscLine("Llavero", 250, 3000)], "misc|llavero|250", -1);
    const input = toSaleInput([...lines, buildLine(item())], "b1", { method: "CASH", tenderedCents: null, walletConfirmed: false });
    expect(input.lines[0]).toEqual({ misc: { name: "Llavero", priceCents: 250 }, quantity: 2000 });
    expect(input.lines[1].productId).toBe("p1");
    expect(saleTotal(lines)).toBe(500);
  });

  it("asks for a name and a price before adding it", () => {
    expect(isSellableMisc("Vela", 300)).toBe(true);
    expect(isSellableMisc("  ", 300)).toBe(false);
    expect(isSellableMisc("Vela", 0)).toBe(false);
    expect(isSellableMisc("Vela", null)).toBe(false);
    expect(isSellableMisc("x".repeat(81), 300)).toBe(false);
  });
});

describe("credit at the counter", () => {
  const rosa = { customerId: "c1", customerName: "Rosa Quispe", balanceCents: 1000, limitCents: 2000, paidNowCents: 0 };

  it("splits what is paid now from what stays owed", () => {
    expect(creditSplit(1500, 500)).toEqual({ paidCents: 500, creditCents: 1000 });
    expect(creditSplit(1500, 0)).toEqual({ paidCents: 0, creditCents: 1500 });
    expect(creditSplit(1500, 2000)).toEqual({ paidCents: 1500, creditCents: 0 });
  });

  it("warns only about what goes past the limit", () => {
    expect(limitWarning(rosa, 1000)).toBeNull();
    expect(limitWarning(rosa, 1500)).toBe("Pasa el límite de Rosa Quispe por S/ 5.00. Se necesita permiso para fiarlo.");
    expect(limitWarning({ ...rosa, limitCents: null }, 300)).toBe("Rosa Quispe no tiene límite de fiado: se necesita permiso para fiar S/ 3.00.");
  });

  it("sends the credit with the sale only when something is owed", () => {
    const line = buildLine(item());
    expect(toSaleInput([line], "b1", { method: "CASH", tenderedCents: null, walletConfirmed: false }, { customerId: "c1", amountCents: 50 }).credit).toEqual({
      customerId: "c1",
      amountCents: 50,
    });
    expect(toSaleInput([line], "b1", { method: "CASH", tenderedCents: null, walletConfirmed: false }, { customerId: "c1", amountCents: 0 }).credit).toBeUndefined();
  });

  it("puts what was owed on the ticket", () => {
    const sale = {
      code: "CI-00000009",
      totalCents: 1500,
      payment: { method: "CASH", amountCents: 500 },
      credit: { customerName: "Rosa Quispe", amountCents: 1000, balanceAfterCents: 2000 },
      lines: [],
    } as unknown as Sale;
    const text = ticketText(sale, "Bodega");
    expect(text).toContain("Pagado: S/ 5.00");
    expect(text).toContain("Fiado: S/ 10.00");
    expect(text).toContain("Saldo de Rosa Quispe: S/ 20.00");
  });
});

describe("texts and saved sale", () => {
  it("reads money the way people type it", () => {
    expect(parseMoney("12")).toBe(1200);
    expect(parseMoney("12,5")).toBe(1250);
    expect(parseMoney("0.05")).toBe(5);
    expect(parseMoney("abc")).toBeNull();
    expect(formatMoney(123456)).toBe("S/ 1,234.56");
  });

  it("shows quantities without useless zeros", () => {
    expect(formatQuantity(250, "KILOGRAM")).toBe("0.25 kg");
    expect(formatQuantity(3000, "UNIT")).toBe("3 und.");
  });

  it("never presents the ticket as a tax receipt", () => {
    const sale = {
      code: "CI-00000003",
      totalCents: 800,
      payment: { method: "YAPE" },
      lines: [{ quantity: 1000, productName: "Aspirina", presentationName: "Blíster", totalCents: 800 }],
    } as Sale;
    const text = ticketText(sale, "Botica Central");
    expect(text).toContain("CONTROL INTERNO CI-00000003");
    expect(text).toContain("No es comprobante de pago.");
    expect(text).not.toMatch(/boleta|factura/i);
  });

  it("recovers a valid sale and ignores damaged data", () => {
    const line = buildLine(item());
    expect(parseDraft(JSON.stringify([line]))).toHaveLength(1);
    expect(parseDraft("{roto")).toEqual([]);
    expect(parseDraft(JSON.stringify([{ key: "x" }]))).toEqual([]);
    expect(parseDraft(null)).toEqual([]);
  });

  it("prints a ticket for a sale kept on the device", () => {
    const lines = addLine(addLine([], buildLine(item())), buildLine(item(), { presentationId: "blister" }));
    const cash = provisionalSale(lines, "branch", { method: "CASH", tenderedCents: 1000, walletConfirmed: false }, "SN-4F2A-0001", "2026-11-20T10:00:00Z");
    expect(cash.code).toBe("SN-4F2A-0001");
    expect(cash.totalCents).toBe(900);
    expect(cash.payment.changeCents).toBe(100);
    expect(cash.payment.walletConfirmed).toBe(true);
    const yape = provisionalSale(lines, "branch", { method: "YAPE", tenderedCents: null, walletConfirmed: true }, "SN-4F2A-0002", "2026-11-20T10:00:00Z");
    expect(yape.payment.walletConfirmed).toBe(false);
  });
});

describe("wholesale prices in the cart", () => {
  const snapshot = {
    tiersByPresentation: { pill: [{ minQuantity: 12, priceCents: 90 }] },
    types: [{ id: "maestro", name: "Maestro de obra", percentOff: 20, fixedPrices: {} }],
  };

  it("quantityUpToTierLowersPrice", () => {
    let lines = [buildLine(item(), { presentationId: "pill", quantity: 11 * 1000 }, { snapshot, customerTypeId: null })];
    expect(lines[0]).toMatchObject({ listPriceCents: 100, normalPriceCents: 100, priceSource: "NORMAL", priceLabel: null });
    lines = changeQuantity(lines, lines[0].key, 1, { snapshot, customerTypeId: null });
    expect(lines[0]).toMatchObject({ listPriceCents: 90, unitPriceCents: 90, normalPriceCents: 100, priceSource: "QUANTITY", priceLabel: "Desde 12 u." });
    lines = changeQuantity(lines, lines[0].key, -1, { snapshot, customerTypeId: null });
    expect(lines[0]).toMatchObject({ listPriceCents: 100, priceSource: "NORMAL" });
  });

  it("changingCustomerRepricesEveryLine", () => {
    const lines = [
      buildLine(item(), { presentationId: "pill" }, { snapshot, customerTypeId: null }),
      buildLine(item(), { presentationId: "blister" }, { snapshot, customerTypeId: null }),
    ];
    const maestro = repriceAll(lines, snapshot, "maestro");
    expect(maestro.map((line) => [line.listPriceCents, line.priceSource])).toEqual([
      [80, "CUSTOMER_TYPE"],
      [640, "CUSTOMER_TYPE"],
    ]);
    const back = repriceAll(maestro, snapshot, null);
    expect(back.map((line) => [line.listPriceCents, line.priceSource])).toEqual([
      [100, "NORMAL"],
      [800, "NORMAL"],
    ]);
  });

  it("manualPriceStaysAtOrBelowWholesale", () => {
    let lines = [buildLine(item(), { presentationId: "pill", quantity: 12 * 1000 }, { snapshot, customerTypeId: null })];
    lines = setUnitPrice(lines, lines[0].key, 95);
    expect(lines[0].unitPriceCents).toBe(90);
    lines = setUnitPrice(lines, lines[0].key, 85);
    lines = repriceAll(lines, snapshot, "maestro");
    expect(lines[0]).toMatchObject({ listPriceCents: 80, unitPriceCents: 80 });
  });

  it("without the extra every line keeps its normal price", () => {
    const line = buildLine(item(), { presentationId: "pill", quantity: 12 * 1000 });
    expect(line).toMatchObject({ listPriceCents: 100, normalPriceCents: 100, priceSource: "NORMAL", priceLabel: null });
  });

  it("the sale carries who it is for and the quote it comes from", () => {
    const input = toSaleInput([buildLine(item())], "b1", { method: "CASH", tenderedCents: null, walletConfirmed: false }, null, { customerId: "c1", quoteId: "q1" });
    expect(input).toMatchObject({ customerId: "c1", quoteId: "q1" });
  });
});

describe("drafts kept before wholesale prices", () => {
  it("take their list price as the normal one", () => {
    const { normalPriceCents, priceSource, priceLabel, ...old } = buildLine(item());
    void normalPriceCents;
    void priceSource;
    void priceLabel;
    expect(parseDraft(JSON.stringify([old]))[0]).toMatchObject({ normalPriceCents: 100, priceSource: "NORMAL", priceLabel: null });
  });
});

describe("a line from a quote", () => {
  it("keeps the quoted price only when it is lower than today's", () => {
    const line = buildLine(item(), { presentationId: "pill" });
    expect(applyQuotedPrice(line, 90, "P-000001")).toMatchObject({ listPriceCents: 90, unitPriceCents: 90, priceSource: "QUOTE", priceLabel: "Proforma P-000001" });
    expect(applyQuotedPrice(line, 120, "P-000001")).toMatchObject({ listPriceCents: 100, priceSource: "NORMAL" });
  });

  it("is not repriced when the customer changes", () => {
    const line = applyQuotedPrice(buildLine(item(), { presentationId: "pill" }), 90, "P-000001");
    expect(repriceAll([line], null, null)[0].listPriceCents).toBe(90);
  });
});
