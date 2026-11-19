import { formatMoney } from "./money";

/** The general IGV rate, the same the server uses: S/ 118.00 carries S/ 18.00. */
export function includedTax(totalCents: number): number {
  return Math.round((totalCents * 18) / 118);
}

/** What enters the shelf: the total, or the total without IGV when the business recovers it from an invoice. */
export function costOf(totalCents: number, recoversTax: boolean): number {
  return recoversTax ? totalCents - includedTax(totalCents) : totalCents;
}

/** Cost of one base unit (thousandths), from what a line cost and how many base units it brought. */
export function unitCost(costCents: number, baseQuantity: number): number {
  return baseQuantity > 0 ? (costCents * 1000) / baseQuantity : 0;
}

/**
 * Keeps the margin the presentation had: if it sold at S/ 5.00 with a cost of S/ 4.00 (20 %), a new cost of S/ 4.50 suggests
 * S/ 5.70. Rounded up to ten céntimos, the way prices are written on a shelf. Null when there is no margin to keep.
 */
export function suggestedPrice(priceCents: number, oldCostCents: number, newCostCents: number): number | null {
  if (priceCents <= 0 || oldCostCents <= 0 || newCostCents <= 0 || oldCostCents >= priceCents) return null;
  const margin = (priceCents - oldCostCents) / priceCents;
  return Math.ceil(newCostCents / (1 - margin) / 10) * 10;
}

export function marginLabel(priceCents: number, costCents: number): string {
  if (priceCents <= 0) return "Sin precio";
  const margin = Math.round(((priceCents - costCents) / priceCents) * 100);
  return `${margin} % de margen`;
}

/** The usual due date: purchase day plus the supplier's credit days, or a week when there are none. */
export function dueDateFrom(purchasedOn: string, creditDays: number | null | undefined): string {
  const date = new Date(`${purchasedOn}T12:00:00Z`);
  date.setUTCDate(date.getUTCDate() + (creditDays && creditDays > 0 ? creditDays : 7));
  return date.toISOString().slice(0, 10);
}

export function dueLabel(daysToDue: number, overdue: boolean): string {
  if (overdue) return daysToDue === -1 ? "Venció ayer" : `Venció hace ${-daysToDue} días`;
  if (daysToDue === 0) return "Vence hoy";
  if (daysToDue === 1) return "Vence mañana";
  return `Vence en ${daysToDue} días`;
}

export function paidLabel(totalCents: number, paidCents: number): string {
  if (paidCents >= totalCents) return "Pagada";
  if (paidCents === 0) return `Por pagar ${formatMoney(totalCents)}`;
  return `Pagó ${formatMoney(paidCents)}, debe ${formatMoney(totalCents - paidCents)}`;
}
