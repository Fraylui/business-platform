import type { PaymentMethod } from "@/lib/api";

const ORDER: PaymentMethod[] = ["CASH", "YAPE", "PLIN", "TRANSFER", "CARD"];

/** Each payment method's part of the total, in a fixed order, leaving out methods with nothing. */
export function mixShares(totals: { method: PaymentMethod; amountCents: number }[]): { method: PaymentMethod; amountCents: number; percent: number }[] {
  const byMethod = ORDER.map((method) => ({
    method,
    amountCents: totals.filter((total) => total.method === method).reduce((sum, total) => sum + total.amountCents, 0),
  })).filter((row) => row.amountCents > 0);
  const sum = byMethod.reduce((total, row) => total + row.amountCents, 0);
  return byMethod.map((row) => ({ ...row, percent: Math.round((row.amountCents / sum) * 1000) / 10 }));
}
