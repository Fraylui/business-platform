import { formatMoney } from "./money";
import type { CashStatus, PaymentMethod } from "@/lib/api";

export type CashMode = CashStatus["mode"];

export const CASH_MODES: { id: CashMode; label: string; detail: string }[] = [
  { id: "INCOME_ONLY", label: "Solo ingresos", detail: "Sin abrir caja. Muestra cuánto efectivo debe haber hoy." },
  { id: "SHARED", label: "Caja compartida", detail: "Una caja para todos. Se abre al empezar y se cierra al terminar." },
  { id: "PER_USER", label: "Caja por turno", detail: "Cada persona abre y cierra su propia caja." },
  { id: "MULTIPLE", label: "Varias cajas", detail: "Cada mostrador tiene su caja con nombre." },
];

export function modeLabel(mode: CashMode): string {
  return CASH_MODES.find((option) => option.id === mode)?.label ?? mode;
}

/** How a count compares with what should be there, in the words a cashier uses. */
export function differenceText(differenceCents: number): { text: string; tone: "ok" | "short" | "over" } {
  if (differenceCents === 0) return { text: "Cuadra exacto", tone: "ok" };
  if (differenceCents < 0) return { text: `Falta ${formatMoney(-differenceCents)}`, tone: "short" };
  return { text: `Sobra ${formatMoney(differenceCents)}`, tone: "over" };
}

/** Every method in the same order as the counter, including the ones with nothing sold. */
export function salesRows(totals: { method: PaymentMethod; amountCents: number }[]): { method: PaymentMethod; amountCents: number }[] {
  const order: PaymentMethod[] = ["CASH", "YAPE", "PLIN", "TRANSFER", "CARD"];
  return order.map((method) => ({ method, amountCents: totals.filter((total) => total.method === method).reduce((sum, total) => sum + total.amountCents, 0) }));
}
