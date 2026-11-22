import { describe, expect, it } from "vitest";
import { isValidDni, isValidRuc, receiptProblem, receiptStatus, startingPick, toReceiptRequest, type ReceiptCustomer, type ReceiptPick } from "./einvoice";

const company: ReceiptCustomer = { id: "c1", displayName: "Ferretería Los Andes", documentType: "RUC", documentNumber: "20100070970" };
const person: ReceiptCustomer = { id: "c2", displayName: "Rosa Quispe", documentType: "DNI", documentNumber: "46779354" };
const nameless: ReceiptCustomer = { id: "c3", displayName: "Juan", documentType: null, documentNumber: null };
const pick = (overrides: Partial<ReceiptPick>): ReceiptPick => ({ kind: "RECEIPT", customer: null, ...overrides });

describe("electronic receipts at the counter", () => {
  it("checks the RUC check digit like the server", () => {
    expect(isValidRuc("20100070970")).toBe(true);
    expect(isValidRuc("10467793549")).toBe(true);
    expect(isValidRuc("20100070971")).toBe(false);
    expect(isValidRuc("30100070970")).toBe(false);
    expect(isValidDni("46779354")).toBe(true);
    expect(isValidDni("4677935")).toBe(false);
  });

  it("asks only for the customer each document needs", () => {
    expect(receiptProblem(pick({ kind: "TICKET" }), 900_000)).toBeNull();
    expect(receiptProblem(pick({}), 70_000)).toBeNull();
    expect(receiptProblem(pick({}), 70_001)).toContain("DNI");
    expect(receiptProblem(pick({ customer: nameless }), 70_001)).toContain("documento");
    expect(receiptProblem(pick({ customer: person }), 70_001)).toBeNull();
    expect(receiptProblem(pick({ kind: "INVOICE" }), 1_000)).toContain("RUC");
    expect(receiptProblem(pick({ kind: "INVOICE", customer: person }), 1_000)).toContain("no tiene RUC");
    expect(receiptProblem(pick({ kind: "INVOICE", customer: company }), 1_000)).toBeNull();
  });

  it("lets a sale on credit name the customer who owes", () => {
    expect(receiptProblem(pick({ kind: "INVOICE" }), 1_000, "Rosa Quispe")).toBeNull();
    expect(receiptProblem(pick({}), 90_000, "Rosa Quispe")).toBeNull();
  });

  it("sends nothing for a ticket and the customer only when there is one", () => {
    expect(toReceiptRequest(pick({ kind: "TICKET" }))).toBeUndefined();
    expect(toReceiptRequest(pick({}))).toEqual({ kind: "RECEIPT" });
    expect(toReceiptRequest(pick({ kind: "INVOICE", customer: company }))).toEqual({ kind: "INVOICE", customerId: "c1" });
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
