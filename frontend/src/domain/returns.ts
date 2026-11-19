import type { Sale } from "@/lib/api";

const ONE = 1000;

/** Thousandths of each sale line already returned by earlier returns. */
export function returnedByLine(sale: Sale): Map<string, number> {
  const returned = new Map<string, number>();
  for (const done of sale.returns ?? []) {
    for (const line of done.lines) returned.set(line.saleLineId, (returned.get(line.saleLineId) ?? 0) + line.quantity);
  }
  return returned;
}

/** What is left to return of each line, in whole units of its presentation. */
export function returnableUnits(sale: Sale): Map<string, number> {
  const returned = returnedByLine(sale);
  return new Map(sale.lines.map((line) => [line.id, Math.floor((line.quantity - (returned.get(line.id) ?? 0)) / ONE)]));
}

/** A void is only for the same day and only when nothing was returned yet. */
export function canVoid(sale: Sale, today: string): boolean {
  const soldOn = new Date(sale.soldAt).toLocaleDateString("en-CA", { timeZone: "America/Lima" });
  return soldOn === today && (sale.returns ?? []).length === 0;
}

/**
 * What a return would do with the money, the same way the server decides it: what was lent comes off the debt first and
 * only the rest is given back.
 */
export function returnPreview(sale: Sale, units: Map<string, number>): { totalCents: number; creditCents: number; refundCents: number } {
  let total = 0;
  for (const line of sale.lines) {
    const count = units.get(line.id) ?? 0;
    if (count > 0) total += Math.round((line.totalCents * count * ONE) / line.quantity);
  }
  const creditReturned = (sale.returns ?? []).reduce((sum, done) => sum + done.creditCents, 0);
  const creditLeft = Math.max(0, (sale.credit?.amountCents ?? 0) - creditReturned);
  const creditCents = Math.min(total, creditLeft);
  return { totalCents: total, creditCents, refundCents: total - creditCents };
}
