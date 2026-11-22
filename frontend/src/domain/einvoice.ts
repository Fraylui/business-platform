/**
 * What the counter needs to ask for an electronic receipt: which document, and for whom. The server checks all of
 * this again; these checks only spare the cashier a round trip with a customer waiting.
 */

export type DocumentChoice = "TICKET" | "RECEIPT" | "INVOICE";
export type BuyerDocument = "NONE" | "DNI" | "RUC" | "FOREIGNER_CARD" | "PASSPORT";

export interface ReceiptPick {
  kind: DocumentChoice;
  documentType: BuyerDocument;
  documentNumber: string;
  name: string;
}

/** A receipt above S/ 700 must name its buyer. */
export const ANONYMOUS_LIMIT_CENTS = 70_000;

const RUC_WEIGHTS = [5, 4, 3, 2, 7, 6, 5, 4, 3, 2];

export function isValidRuc(ruc: string): boolean {
  if (!/^(10|15|16|17|20)\d{9}$/.test(ruc)) return false;
  const sum = RUC_WEIGHTS.reduce((total, weight, index) => total + Number(ruc[index]) * weight, 0);
  const check = 11 - (sum % 11);
  return Number(ruc[10]) === (check === 10 ? 0 : check === 11 ? 1 : check);
}

export const isValidDni = (dni: string) => /^\d{8}$/.test(dni);

export function startingPick(defaultDocument: string | undefined, allowed: { receipt: boolean; invoice: boolean }): ReceiptPick {
  const kind: DocumentChoice = defaultDocument === "RECEIPT" && allowed.receipt ? "RECEIPT" : "TICKET";
  return { kind, documentType: "NONE", documentNumber: "", name: "" };
}

/** Why the chosen document cannot go yet, in words for the cashier, or null when it can. */
export function receiptProblem(pick: ReceiptPick, totalCents: number): string | null {
  const number = pick.documentNumber.trim();
  const name = pick.name.trim();
  if (pick.kind === "TICKET") return null;
  if (pick.kind === "INVOICE") {
    if (!isValidRuc(number)) return "Escribe un RUC válido de 11 números.";
    if (!name) return "Escribe la razón social del cliente.";
    return null;
  }
  if (pick.documentType === "NONE") {
    return totalCents > ANONYMOUS_LIMIT_CENTS ? "Una boleta de más de S/ 700 lleva el DNI del cliente." : null;
  }
  if (pick.documentType === "DNI" && !isValidDni(number)) return "El DNI tiene 8 números.";
  if (pick.documentType === "RUC" && !isValidRuc(number)) return "Escribe un RUC válido de 11 números.";
  if (!/^[A-Za-z0-9]{4,15}$/.test(number) && pick.documentType !== "DNI" && pick.documentType !== "RUC") return "Revisa el número de documento.";
  if (!name) return "Escribe el nombre del cliente.";
  return null;
}

/** What the sale request carries; a plain ticket carries nothing. */
export function toReceiptRequest(pick: ReceiptPick): { kind: "RECEIPT" | "INVOICE"; buyer?: { documentType: BuyerDocument; documentNumber: string; name: string } } | undefined {
  if (pick.kind === "TICKET") return undefined;
  const documentType = pick.kind === "INVOICE" ? "RUC" : pick.documentType;
  if (documentType === "NONE") return { kind: pick.kind };
  return { kind: pick.kind, buyer: { documentType, documentNumber: pick.documentNumber.trim(), name: pick.name.trim().replace(/\s+/g, " ") } };
}

export const DOCUMENT_TITLES: Record<string, string> = {
  RECEIPT: "Boleta de venta electrónica",
  INVOICE: "Factura electrónica",
  CREDIT_NOTE: "Nota de crédito electrónica",
};

/** Where the receipt stands with the tax office, in the words the owner reads. */
export function receiptStatus(status: string): { label: string; tone: "stamp" | "notebook" | "danger" } {
  switch (status) {
    case "ACCEPTED":
      return { label: "Aceptado por SUNAT", tone: "stamp" };
    case "OBSERVED":
      return { label: "Aceptado con observaciones", tone: "stamp" };
    case "REJECTED":
      return { label: "Rechazado por SUNAT", tone: "danger" };
    case "VOID_REQUESTED":
    case "VOIDED":
      return { label: "Anulado", tone: "danger" };
    default:
      return { label: "Enviándose a SUNAT", tone: "notebook" };
  }
}
