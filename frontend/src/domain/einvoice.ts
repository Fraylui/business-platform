/**
 * What the counter needs to ask for an electronic receipt: which document, and for whom. The server checks all of
 * this again; these checks only spare the cashier a round trip with a customer waiting.
 */

export type DocumentChoice = "TICKET" | "RECEIPT" | "INVOICE";

/** The customer of the list a receipt is made out to, as the counter shows them. */
export interface ReceiptCustomer {
  id: string;
  displayName: string;
  documentType?: "DNI" | "RUC" | "CE" | null;
  documentNumber?: string | null;
}

export interface ReceiptPick {
  kind: DocumentChoice;
  customer: ReceiptCustomer | null;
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
  return { kind, customer: null };
}

/**
 * Why the chosen document cannot go yet, in words for the cashier, or null when it can. A sale on credit already
 * names the customer who owes, so it needs no other. The server checks it all again, with the business's own rules.
 */
export function receiptProblem(pick: ReceiptPick, totalCents: number, lentTo: string | null = null): string | null {
  if (pick.kind === "TICKET") return null;
  const customer = pick.customer;
  if (pick.kind === "INVOICE") {
    if (!customer) return lentTo ? null : "Elige el cliente con RUC para la factura.";
    if (customer.documentType !== "RUC" || !isValidRuc(customer.documentNumber ?? "")) return `${customer.displayName} no tiene RUC. Elige otro cliente o complétalo en su ficha.`;
    return null;
  }
  if (totalCents > ANONYMOUS_LIMIT_CENTS && !lentTo && !(customer?.documentNumber)) {
    return "Una boleta de más de S/ 700 lleva el DNI del cliente: elige un cliente con documento.";
  }
  return null;
}

/** What the sale request carries; a plain ticket carries nothing. */
export function toReceiptRequest(pick: ReceiptPick): { kind: "RECEIPT" | "INVOICE"; customerId?: string } | undefined {
  if (pick.kind === "TICKET") return undefined;
  return pick.customer ? { kind: pick.kind, customerId: pick.customer.id } : { kind: pick.kind };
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
