import { describe, expect, it } from "vitest";
import { addValues, axesFrom, buildCombinations, combinationKey, combinations, pickVariant, valueChoice } from "./variants";

describe("variant axes", () => {
  it("splits typed values and skips repeats in any case", () => {
    expect(addValues(["S"], " m, L ;s\nXL ")).toEqual(["S", "m", "L", "XL"]);
  });

  it("combines sizes by colors in reading order", () => {
    expect(
      combinations([
        { name: "Talla", values: ["S", "M"] },
        { name: "Color", values: ["Negro", "Rojo"] },
      ]),
    ).toEqual([
      ["S", "Negro"],
      ["S", "Rojo"],
      ["M", "Negro"],
      ["M", "Rojo"],
    ]);
  });

  it("leaves out an axis with no values", () => {
    expect(combinations([{ name: "Talla", values: ["S"] }, { name: "Color", values: [] }])).toEqual([["S"]]);
  });

  it("keeps the id and barcode of combinations that existed and drops those switched off", () => {
    const axes = [{ name: "Talla", values: ["S", "M"] }];
    const result = buildCombinations(axes, [{ key: "x", id: "v1", values: ["s"], name: "s", barcode: "123" }], new Set([combinationKey(["M"])]));
    expect(result).toEqual([{ key: combinationKey(["S"]), id: "v1", values: ["S"], name: "S", barcode: "123" }]);
  });

  it("reads the axes back from saved variants", () => {
    expect(axesFrom(["Talla", "Color"], [{ values: ["S", "Negro"] }, { values: ["M", "Negro"] }])).toEqual([
      { name: "Talla", values: ["S", "M"] },
      { name: "Color", values: ["Negro"] },
    ]);
  });
});

describe("choosing at the counter", () => {
  const variants = [
    { id: "a", values: ["S", "Negro"], available: 2 },
    { id: "b", values: ["M", "Negro"], available: 0 },
    { id: "c", values: ["M", "Rojo"], available: 1 },
  ];
  it("finds the variant once both are picked", () => {
    expect(pickVariant(variants, ["M", "Rojo"])?.id).toBe("c");
    expect(pickVariant(variants, ["M", null])).toBeUndefined();
  });
  it("says which values still make sense with the other pick", () => {
    expect(valueChoice(variants, ["S", null], 1, "Rojo")).toEqual({ exists: false, available: 0 });
    expect(valueChoice(variants, [null, "Negro"], 0, "M")).toEqual({ exists: true, available: 0 });
    expect(valueChoice(variants, [null, null], 0, "M")).toEqual({ exists: true, available: 1 });
  });
});
