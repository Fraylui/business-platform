import type { MyAccess, ReceiveInput, Transfer, TransferStatus } from "@/lib/api";

/** Said, exactly, on every transfer document: it is internal control, never the tax office's dispatch guide. */
export const TRANSFER_NOTICE = "Documento interno de traslado. No reemplaza a la guía de remisión.";

const MAX_REASON = 120;
const ONE = 1000;

const STATUS_LABELS: Record<TransferStatus, string> = {
  IN_TRANSIT: "En camino",
  RECEIVED: "Recibido",
  RECEIVED_SHORT: "Recibido con diferencia",
  CANCELLED: "Cancelado",
};

export const TRANSFER_STATUSES: TransferStatus[] = ["IN_TRANSIT", "RECEIVED", "RECEIVED_SHORT", "CANCELLED"];

export function transferStatusLabel(status: TransferStatus): string {
  return STATUS_LABELS[status];
}

/** Thousandths of a presentation, as the person reads them: 12 000 is "12", 1 500 is "1.5". */
export function units(thousandths: number): string {
  return (thousandths / ONE).toLocaleString("es-PE", { maximumFractionDigits: 3, useGrouping: false });
}

/** Reads "9", "2.5" or "2,5" as thousandths; null when it is not a quantity with up to three decimals. */
export function parseQuantity(text: string): number | null {
  const clean = text.trim().replace(",", ".");
  if (!/^\d+(\.\d{1,3})?$/.test(clean)) return null;
  return Math.round(Number(clean) * ONE);
}

/** One line of the receipt as the person fills it in: what arrived and, when less, why. */
export interface ReceiveRow {
  lineId: string;
  name: string;
  sent: number;
  /** Typed units, such as "9" or "2.5"; for serial goods it follows the serials that arrived. */
  received: string;
  reason: string;
  serials: string[];
  arrivedSerials: string[];
}

/** Everything starts as arrived: the person corrects only what came short. */
export function receiveDraft(transfer: Transfer): ReceiveRow[] {
  return transfer.lines.map((line) => ({
    lineId: line.id,
    name: line.productName,
    sent: line.quantity,
    received: units(line.quantity),
    reason: "",
    serials: line.serials,
    arrivedSerials: [...line.serials],
  }));
}

function receivedOf(row: ReceiveRow): number | null {
  return row.serials.length > 0 ? row.arrivedSerials.length * ONE : parseQuantity(row.received);
}

/** The same checks as the server, in its words, so the person sees them before sending. */
export function receiveProblem(rows: ReceiveRow[]): string | null {
  for (const row of rows) {
    const received = receivedOf(row);
    if (received === null || received < 0) return `Revisa cuánto llegó de ${row.name}.`;
    if (received > row.sent) return "No se puede recibir más de lo que se envió.";
    const reason = row.reason.trim();
    if (received < row.sent && (!reason || reason.length > MAX_REASON)) return `Di en pocas palabras por qué llegó menos de ${row.name}.`;
  }
  return null;
}

/** What the server takes; call only when {@link receiveProblem} says nothing. */
export function toReceiveInput(rows: ReceiveRow[]): ReceiveInput {
  return {
    lines: rows.map((row) => {
      const received = receivedOf(row) ?? 0;
      return {
        lineId: row.lineId,
        quantity: received,
        serials: row.serials.length > 0 ? row.arrivedSerials : undefined,
        reason: received < row.sent ? row.reason.trim() : undefined,
      };
    }),
  };
}

export interface TransferPrintLine {
  description: string;
  sent: string;
  received: string | null;
  detail: string | null;
}

export interface TransferPrintModel {
  tradeName: string;
  title: string;
  route: string;
  notice: string;
  note: string | null;
  sentBy: string | null;
  lines: TransferPrintLine[];
}

/** The document that travels with the goods, the same on a ticket and on an A4 sheet. It never shows costs. */
export function transferPrintModel(transfer: Transfer, tradeName: string): TransferPrintModel {
  return {
    tradeName,
    title: `Traslado ${transfer.code}`,
    route: `De ${transfer.fromBranchName} a ${transfer.toBranchName}`,
    notice: TRANSFER_NOTICE,
    note: transfer.note?.trim() || null,
    sentBy: transfer.sentByName?.trim() || null,
    lines: transfer.lines.map((line) => {
      const received = line.receivedQuantity === undefined || line.receivedQuantity === null ? null : units(line.receivedQuantity);
      const short = received !== null && line.receivedQuantity < line.quantity;
      return {
        description: `${line.productName} (${line.presentationName})`,
        sent: units(line.quantity),
        received,
        detail: short ? `Llegó ${received}: ${line.reason}` : line.serials.length > 0 ? `Series: ${line.serials.join(", ")}` : null,
      };
    }),
  };
}

/** Whoever may send from one branch and receive in the other can do both in one step. */
export function canSendAndReceive(access: MyAccess, fromId: string, toId: string): boolean {
  if (access.owner) return true;
  const scope = access.permissions.STOCK_TRANSFER;
  if (!scope) return false;
  if (scope === "ALL" || access.allBranches) return true;
  return access.branchIds.includes(fromId) && access.branchIds.includes(toId);
}
