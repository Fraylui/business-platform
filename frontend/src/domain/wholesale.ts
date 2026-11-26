import { formatMoney } from "./money";
import type { CustomerType, PriceTier, WholesaleSnapshot } from "@/lib/api";

export type { CustomerType, PriceTier, WholesaleSnapshot };

/**
 * Which price a line takes, the same rule the server applies (WholesaleRules): the lowest that applies wins and discounts
 * never add up. No wholesale price is ever above the normal one.
 */

export type PriceSource = "NORMAL" | "QUANTITY" | "CUSTOMER_TYPE" | "QUOTE";

export interface PricedLine {
  priceCents: number;
  source: PriceSource;
  /** The words beside the price; null at the normal price. */
  label: string | null;
}

/** What the counter needs to price a line: the business's wholesale prices and the kind of customer the sale is for. */
export interface WholesalePricing {
  snapshot: WholesaleSnapshot;
  customerTypeId: string | null;
}

export const MAX_TIERS = 3;
const ONE = 1000;
/** The hint for the next tier appears when this many units or fewer are missing. */
const HINT_WITHIN_UNITS = 3;

/** Ties keep the earlier source: normal, then quantity, then the customer's type. */
export function bestPrice(normalCents: number, presentationId: string, tiers: PriceTier[], quantityThousandths: number, type: CustomerType | null): PricedLine {
  let best: PricedLine = { priceCents: normalCents, source: "NORMAL", label: null };
  for (const tier of tiers) {
    if (quantityThousandths >= tier.minQuantity * ONE && tier.priceCents < best.priceCents) {
      best = { priceCents: tier.priceCents, source: "QUANTITY", label: `Desde ${tier.minQuantity} u.` };
    }
  }
  if (type) {
    const price = typePrice(normalCents, presentationId, type);
    if (price < best.priceCents) best = { priceCents: price, source: "CUSTOMER_TYPE", label: `Precio ${type.name}` };
  }
  return best;
}

/** The lower of the type's fixed price and its percentage off, which rounds down to the cent. */
export function typePrice(normalCents: number, presentationId: string, type: CustomerType): number {
  const byPercent = Math.floor((normalCents * (100 - type.percentOff)) / 100);
  const fixed = type.fixedPrices[presentationId];
  return fixed === undefined ? byPercent : Math.min(fixed, byPercent);
}

/** Prices a line of a presentation with what the device knows; without wholesale prices it is the normal price. */
export function priceFor(pricing: WholesalePricing | null | undefined, normalCents: number, presentationId: string, quantityThousandths: number): PricedLine {
  if (!pricing) return { priceCents: normalCents, source: "NORMAL", label: null };
  const tiers = pricing.snapshot.tiersByPresentation[presentationId] ?? [];
  const type = pricing.snapshot.types.find((candidate) => candidate.id === pricing.customerTypeId) ?? null;
  return bestPrice(normalCents, presentationId, tiers, quantityThousandths, type);
}

/** "Desde 12 u.: S/ 4.50" when the next tier is three units away or closer, so the cashier can offer it. */
export function nextTierHint(tiers: PriceTier[], quantityThousandths: number): string | null {
  const next = tiers.find((tier) => tier.minQuantity * ONE > quantityThousandths);
  if (!next) return null;
  return next.minQuantity * ONE - quantityThousandths <= HINT_WITHIN_UNITS * ONE ? `Desde ${next.minQuantity} u.: ${formatMoney(next.priceCents)}` : null;
}

/** Tiers go up in quantity and down in price, and every one is below the normal price. The message, or null. */
export function validateTiers(normalCents: number, tiers: PriceTier[]): string | null {
  if (tiers.length > MAX_TIERS) return `Puedes poner hasta ${MAX_TIERS} precios por cantidad.`;
  let lastQuantity = 1;
  let lastPrice = normalCents;
  for (const tier of tiers) {
    if (tier.minQuantity <= lastQuantity) return "Cada precio por cantidad empieza desde más unidades que el anterior, y desde 2 como mínimo.";
    if (tier.priceCents < 0 || tier.priceCents >= lastPrice) return "Cada precio por cantidad debe ser menor que el normal y que el anterior.";
    lastQuantity = tier.minQuantity;
    lastPrice = tier.priceCents;
  }
  return null;
}
