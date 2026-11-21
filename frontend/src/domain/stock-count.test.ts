import { describe, expect, it } from "vitest";
import { countProgress, forReview, itemsToCount } from "./stock-count";
import { hasAllWords, plainText } from "./text";

const item = (name: string) => ({ productId: name, variantId: name, name, unit: "UNIT" });

describe("stock count", () => {
  it("finds what is left to count by any words, without accents", () => {
    const pending = [item("Arroz Costeño 1 kg"), item("Azúcar rubia"), item("Leche Gloria")];
    expect(itemsToCount(pending, "azucar").map((found) => found.name)).toEqual(["Azúcar rubia"]);
    expect(itemsToCount(pending, "1 kg arroz").map((found) => found.name)).toEqual(["Arroz Costeño 1 kg"]);
    expect(itemsToCount(pending, "")).toHaveLength(3);
  });

  it("says how far the count has gone", () => {
    expect(countProgress(0, 12)).toBe("Faltan contar 12 productos");
    expect(countProgress(3, 9)).toBe("Contaste 3 · faltan 9");
    expect(countProgress(5, 0)).toBe("Contaste 5 productos, no falta ninguno");
  });

  it("puts the largest differences first for review", () => {
    const lines = [
      { ...item("A"), counted: 1, difference: 0 },
      { ...item("B"), counted: 1, difference: -3000 },
      { ...item("C"), counted: 1, difference: 1000 },
    ];
    expect(forReview(lines).map((line) => line.name)).toEqual(["B", "C", "A"]);
  });

  it("searches text the way people type it", () => {
    expect(plainText("  Ñandú ÁGIL ")).toBe("nandu agil");
    expect(hasAllWords("Leche Gloria azul", "gloria LECHE")).toBe(true);
    expect(hasAllWords("Leche Gloria", "pura")).toBe(false);
  });
});
