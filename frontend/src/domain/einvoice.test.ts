import { describe, expect, it } from "vitest";
import { isValidRuc, receiptProblem, receiptStatus, startingPick, toReceiptRequest, type ReceiptPick } from "./einvoice";

const pick = (overrides: Partial<ReceiptPick>): ReceiptPick => ({ kind: "RECEIPT", documentType: "NONE", documentNumber: "", name: "", ...overrides });

describe("electronic receipts at the counter", () => {
  it("checks the RUC check digit like the server", () => {
    expect(isValidRuc("20100070970")).toBe(true);
    expect(isValidRuc("10467793549")).toBe(true);
    expect(isValidRuc("20100070971")).toBe(false);
    expect(isValidRuc("30100070970")).toBe(false);
  });

  it("asks only what each document needs", () => {
    expect(receiptProblem(pick({ kind: "TICKET" }), 900_000)).toBeNull();
    expect(receiptProblem(pick({}), 70_000)).toBeNull();
    expect(receiptProblem(pick({}), 70_001)).toContain("DNI");
    expect(receiptProblem(pick({ documentType: "DNI", documentNumber: "4677935", name: "Rosa" }), 1_000)).toContain("8 números");
    expect(receiptProblem(pick({ documentType: "DNI", documentNumber: "46779354", name: "" }), 1_000)).toContain("nombre");
    expect(receiptProblem(pick({ kind: "INVOICE", documentNumber: "20100070971", name: "X" }), 1_000)).toContain("RUC");
    expect(receiptProblem(pick({ kind: "INVOICE", documentNumber: "20100070970", name: "" }), 1_000)).toContain("razón social");
    expect(receiptProblem(pick({ kind: "INVOICE", documentNumber: "20100070970", name: "Supermercados" }), 1_000)).toBeNull();
  });

  it("sends nothing for a ticket and the buyer only when there is one", () => {
    expect(toReceiptRequest(pick({ kind: "TICKET" }))).toBeUndefined();
    expect(toReceiptRequest(pick({}))).toEqual({ kind: "RECEIPT" });
    expect(toReceiptRequest(pick({ kind: "INVOICE", documentType: "DNI", documentNumber: " 20100070970 ", name: "  Super   Peruanos " }))).toEqual({
      kind: "INVOICE",
      buyer: { documentType: "RUC", documentNumber: "20100070970", name: "Super Peruanos" },
    });
  });

  it("starts from the business default only when it is allowed", () => {
    expect(startingPick("RECEIPT", { receipt: true, invoice: false }).kind).toBe("RECEIPT");
    expect(startingPick("RECEIPT", { receipt: false, invoice: false }).kind).toBe("TICKET");
    expect(startingPick("ASK", { receipt: true, invoice: true }).kind).toBe("TICKET");
  });

  it("names every status in plain words", () => {
    expect(receiptStatus("ACCEPTED").tone).toBe("stamp");
    expect(receiptStatus("REJECTED").label).toContain("Rechazado");
    expect(receiptStatus("SIGNED").label).toContain("Enviándose");
  });
});
