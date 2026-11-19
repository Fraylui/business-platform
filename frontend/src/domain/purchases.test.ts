import { describe, expect, it } from "vitest";
import { costOf, dueDateFrom, dueLabel, includedTax, marginLabel, paidLabel, suggestedPrice, unitCost } from "./purchases";

describe("purchases", () => {
  it("takes the IGV out of the cost only when the business recovers it", () => {
    expect(includedTax(11800)).toBe(1800);
    expect(costOf(11800, true)).toBe(10000);
    expect(costOf(11800, false)).toBe(11800);
  });

  it("knows the cost of one unit from a box", () => {
    expect(unitCost(9600, 24000)).toBe(400);
  });

  it("suggests the price that keeps the same margin", () => {
    expect(suggestedPrice(500, 400, 450)).toBe(570);
    expect(suggestedPrice(500, 400, 400)).toBe(500);
    expect(suggestedPrice(500, 0, 450)).toBeNull();
    expect(suggestedPrice(500, 600, 450)).toBeNull();
    expect(marginLabel(500, 400)).toBe("20 % de margen");
  });

  it("dates the debt with the supplier's usual credit", () => {
    expect(dueDateFrom("2026-11-19", 15)).toBe("2026-12-04");
    expect(dueDateFrom("2026-11-19", null)).toBe("2026-11-26");
    expect(dueLabel(0, false)).toBe("Vence hoy");
    expect(dueLabel(3, false)).toBe("Vence en 3 días");
    expect(dueLabel(-2, true)).toBe("Venció hace 2 días");
  });

  it("says plainly how much is still owed", () => {
    expect(paidLabel(9600, 9600)).toBe("Pagada");
    expect(paidLabel(9600, 0)).toBe("Por pagar S/ 96.00");
    expect(paidLabel(9600, 1000)).toBe("Pagó S/ 10.00, debe S/ 86.00");
  });
});
