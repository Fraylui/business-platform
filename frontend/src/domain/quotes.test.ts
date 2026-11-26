import { describe, expect, it } from "vitest";
import { quotePrintModel, quoteStatusLabel, quoteWhatsappText } from "./quotes";
import type { QuoteDetail } from "@/lib/api";

function quote(overrides: Partial<QuoteDetail> = {}): QuoteDetail {
  return {
    id: "q1",
    number: 1,
    code: "P-000001",
    branchId: "b1",
    customerId: "",
    customerName: "Rosa Quispe",
    buyer: { firstNames: "Rosa", paternalSurname: "Quispe", maternalSurname: "", phone: "987654321" },
    validUntil: "2026-12-03",
    status: "OPEN",
    saleId: "",
    totalCents: 5400,
    createdAt: "2026-11-26T15:00:00Z",
    createdBy: "p1",
    createdByName: "Ana Quispe",
    lines: [
      {
        productId: "x",
        variantId: "v",
        presentationId: "u",
        productName: "Clavos 2\"",
        variantName: "Única",
        presentationName: "Kilo",
        quantity: 12_000,
        normalPriceCents: 500,
        unitPriceCents: 450,
        totalCents: 5400,
        priceSource: "QUANTITY",
      },
    ],
    ...overrides,
  };
}

describe("quotes", () => {
  it("whatsappTextHasNumberTotalValidityAndNotice", () => {
    const text = quoteWhatsappText(quote(), "Ferretería El Clavo");
    expect(text).toContain("Proforma. No es comprobante de pago");
    expect(text).toContain("P-000001");
    expect(text).toContain("Válida hasta");
    expect(text).toContain("3 dic. 2026");
    expect(text).toContain("S/ 54.00");
    expect(text).toContain("Ferretería El Clavo");
    expect(text).toContain("12 × Clavos 2\" (Kilo)");
  });

  it("expiredLabelWhenPastValidUntil", () => {
    expect(quoteStatusLabel("EXPIRED")).toBe("Vencida");
    expect(quoteStatusLabel("OPEN")).toBe("Vigente");
    expect(quoteStatusLabel("CONVERTED")).toBe("Convertida en venta");
    expect(quoteStatusLabel("VOIDED")).toBe("Anulada");
  });

  it("printModelShowsIgvIncluded", () => {
    const model = quotePrintModel(quote(), "Ferretería El Clavo");
    expect(model.title).toBe("Proforma P-000001");
    expect(model.notice).toBe("Proforma. No es comprobante de pago");
    expect(model.taxNote).toBe("Precios con IGV incluido");
    expect(model.validity).toBe("Válida hasta el 3 dic. 2026");
    expect(model.lines[0]).toEqual({ description: "Clavos 2\" (Kilo)", quantity: "12", unitPrice: "S/ 4.50", total: "S/ 54.00", normalPrice: "S/ 5.00" });
    expect(model.total).toBe("S/ 54.00");
    expect(model.forWhom).toBe("Rosa Quispe · 987654321");
  });

  it("a quote for nobody says so", () => {
    expect(quotePrintModel(quote({ customerName: "", buyer: null as unknown as QuoteDetail["buyer"] }), "X").forWhom).toBeNull();
  });
});
