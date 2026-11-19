import type { CounterLine } from "./counter";
import { dueLabel } from "./purchases";

/** Only registered goods can be held: no services, no miscellaneous items, no prescription medicines. */
export function holdBlocker(lines: CounterLine[]): string | null {
  if (lines.length === 0) return "Agrega los productos que se separan.";
  const blocked = lines.find((line) => line.misc || line.item.service || line.item.requiresPrescription);
  return blocked ? `${blocked.item.name} no se puede separar.` : null;
}

/** Days from one calendar day to another, both written as YYYY-MM-DD. */
export function daysBetween(from: string, to: string): number {
  return Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000);
}

export function addDays(day: string, days: number): string {
  const date = new Date(`${day}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, 10);
}

/** How a held layaway stands against its due date. */
export function layawayDue(today: string, dueOn: string): string {
  const days = daysBetween(today, dueOn);
  return dueLabel(days, days < 0);
}

/** Share of the total already paid, from 0 to 100. */
export function paidShare(totalCents: number, paidCents: number): number {
  if (totalCents <= 0) return 0;
  return Math.min(100, Math.round((paidCents * 100) / totalCents));
}

/** The method most of the money came in by, the same way the server picks it for a refund. */
export function mainMethod<T extends string>(payments: { method: T; amountCents: number }[]): T | null {
  const totals = new Map<T, number>();
  for (const payment of payments) totals.set(payment.method, (totals.get(payment.method) ?? 0) + payment.amountCents);
  let best: T | null = null;
  for (const [method, total] of totals) if (best === null || total > (totals.get(best) ?? 0)) best = method;
  return best;
}
