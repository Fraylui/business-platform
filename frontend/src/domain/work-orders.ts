import { formatMoney } from "./money";

export type WorkOrderStatus = "RECEIVED" | "QUOTED" | "IN_PROGRESS" | "READY" | "DELIVERED" | "CANCELLED";
export type ApprovalMethod = "IN_PERSON" | "WHATSAPP" | "CALL" | "SIGNED";

export const STATUS_LABELS: Record<WorkOrderStatus, string> = {
  RECEIVED: "Recibido",
  QUOTED: "Presupuestado",
  IN_PROGRESS: "En trabajo",
  READY: "Listo para entregar",
  DELIVERED: "Entregado",
  CANCELLED: "Cancelado",
};

export const METHOD_LABELS: Record<ApprovalMethod, string> = {
  IN_PERSON: "En persona",
  WHATSAPP: "WhatsApp",
  CALL: "Llamada",
  SIGNED: "Firmó la orden",
};

/** The real order of a workshop's day, to show where each order stands. */
export const STEPS: { status: WorkOrderStatus; label: string }[] = [
  { status: "RECEIVED", label: "Recibido" },
  { status: "QUOTED", label: "Presupuesto" },
  { status: "IN_PROGRESS", label: "En trabajo" },
  { status: "READY", label: "Listo" },
  { status: "DELIVERED", label: "Entregado" },
];

export function stepIndex(status: WorkOrderStatus): number {
  return STEPS.findIndex((step) => step.status === status);
}

interface OrderShape {
  status: WorkOrderStatus;
  pendingCount: number;
  approvedCents: number;
  items: { decision: string }[];
}

/** The one thing to do next, so the screen always shows a clear main action. */
export function nextAction(order: OrderShape): "QUOTE" | "ASK" | "START" | "FINISH" | "CHARGE" | null {
  if (order.status === "DELIVERED" || order.status === "CANCELLED") return null;
  if (order.items.length === 0) return "QUOTE";
  if (order.pendingCount > 0) return "ASK";
  if (order.approvedCents === 0) return "QUOTE";
  if (order.status === "QUOTED" || order.status === "RECEIVED") return "START";
  if (order.status === "IN_PROGRESS") return "FINISH";
  return "CHARGE";
}

/** Only registered goods and services that can leave the shelf without choosing a serial or checking a prescription. */
export function canQuote(item: { availability: string; tracking: string; requiresPrescription: boolean }): boolean {
  return item.tracking !== "SERIAL" && !item.requiresPrescription && item.availability !== "BLOCKED" && item.availability !== "EXPIRED";
}

export function readyMessage(customerName: string, description: string, totalCents: number, tradeName: string): string {
  const first = customerName.split(" ")[0];
  return `Hola ${first}, tu ${description} ya está listo en ${tradeName}. Total a pagar: ${formatMoney(totalCents)}. ¡Te esperamos!`;
}

export function quoteMessage(customerName: string, description: string, items: { productName: string; totalCents: number }[], tradeName: string): string {
  const first = customerName.split(" ")[0];
  const lines = items.map((item) => `• ${item.productName}: ${formatMoney(item.totalCents)}`).join("\n");
  const total = items.reduce((sum, item) => sum + item.totalCents, 0);
  return `Hola ${first}, este es el presupuesto de tu ${description} en ${tradeName}:\n${lines}\nTotal: ${formatMoney(total)}.\n¿Lo apruebas?`;
}
