import { describe, expect, it } from "vitest";
import { bestPrice, nextTierHint, validateTiers, type CustomerType, type PriceTier } from "./wholesale";

// The same cases, with the same numbers, as WholesaleRulesTests in the server: both sides must price a line alike.
const ONE = 1000;
const PRESENTATION = "pres-1";
const TIERS: PriceTier[] = [
  { minQuantity: 12, priceCents: 450 },
  { minQuantity: 50, priceCents: 420 },
];

function maestro(percentOff: number, fixedPrices: Record<string, number> = {}): CustomerType {
  return { id: "t1", name: "Maestro de obra", percentOff, fixedPrices };
}

describe("the price a line takes", () => {
  it("tierFromTwelveAppliesAtTwelve", () => {
    expect(bestPrice(500, PRESENTATION, TIERS, 12 * ONE, null)).toEqual({ priceCents: 450, source: "QUANTITY", label: "Desde 12 u." });
  });

  it("elevenKeepsNormal", () => {
    expect(bestPrice(500, PRESENTATION, TIERS, 11 * ONE, null)).toEqual({ priceCents: 500, source: "NORMAL", label: null });
  });

  it("fractionalQuantityBelowTierKeepsNormal", () => {
    expect(bestPrice(500, PRESENTATION, TIERS, 11_500, null).source).toBe("NORMAL");
  });

  it("fiftyUsesSecondTier", () => {
    expect(bestPrice(500, PRESENTATION, TIERS, 50 * ONE, null).priceCents).toBe(420);
  });

  it("typePercentRoundsDown", () => {
    expect(bestPrice(333, PRESENTATION, [], ONE, maestro(10))).toEqual({ priceCents: 299, source: "CUSTOMER_TYPE", label: "Precio Maestro de obra" });
  });

  it("typeFixedPriceBeatsPercent", () => {
    expect(bestPrice(500, PRESENTATION, [], ONE, maestro(10, { [PRESENTATION]: 400 }))).toEqual({
      priceCents: 400,
      source: "CUSTOMER_TYPE",
      label: "Precio Maestro de obra",
    });
  });

  it("fixedPriceOfAnotherPresentationIsIgnored", () => {
    expect(bestPrice(500, PRESENTATION, [], ONE, maestro(0, { other: 100 })).source).toBe("NORMAL");
  });

  it("lowestWinsNoStacking", () => {
    expect(bestPrice(500, PRESENTATION, TIERS, 12 * ONE, maestro(10, { [PRESENTATION]: 460 }))).toEqual({
      priceCents: 450,
      source: "QUANTITY",
      label: "Desde 12 u.",
    });
  });

  it("zeroPercentTypeKeepsNormal", () => {
    expect(bestPrice(500, PRESENTATION, [], ONE, maestro(0)).source).toBe("NORMAL");
  });
});

describe("checking tiers before saving them", () => {
  it("validTiersPass", () => {
    expect(validateTiers(500, TIERS)).toBeNull();
    expect(validateTiers(500, [])).toBeNull();
  });

  it("tierEqualToNormalRejected", () => {
    expect(validateTiers(500, [{ minQuantity: 12, priceCents: 500 }])).toMatch(/menor que el normal/);
  });

  it("tiersMustRiseInQuantityAndFallInPrice", () => {
    expect(validateTiers(500, [{ minQuantity: 12, priceCents: 450 }, { minQuantity: 10, priceCents: 440 }])).toMatch(/más unidades/);
    expect(validateTiers(500, [{ minQuantity: 12, priceCents: 450 }, { minQuantity: 50, priceCents: 460 }])).toMatch(/menor/);
  });

  it("fourTiersRejected", () => {
    const four = [2, 3, 4, 5].map((minQuantity, index) => ({ minQuantity, priceCents: 490 - index * 10 }));
    expect(validateTiers(500, four)).toMatch(/hasta 3/);
  });

  it("minQuantityOneRejected", () => {
    expect(validateTiers(500, [{ minQuantity: 1, priceCents: 450 }])).toMatch(/desde 2/);
  });

  it("negativeTierPriceRejected", () => {
    expect(validateTiers(500, [{ minQuantity: 12, priceCents: -1 }])).not.toBeNull();
  });
});

describe("the hint for the next tier", () => {
  it("nextTierHintShowsWithinThree", () => {
    expect(nextTierHint(TIERS, 9 * ONE)).toBe("Desde 12 u.: S/ 4.50");
    expect(nextTierHint(TIERS, 8 * ONE)).toBeNull();
    expect(nextTierHint(TIERS, 12 * ONE)).toBeNull();
    expect(nextTierHint(TIERS, 48 * ONE)).toBe("Desde 50 u.: S/ 4.20");
    expect(nextTierHint([], 9 * ONE)).toBeNull();
  });
});
