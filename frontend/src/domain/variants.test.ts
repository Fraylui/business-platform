import { describe, expect, it } from "vitest";
import { addValues, axesFrom, buildCombinations, combinationKey, combinations } from "./variants";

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
