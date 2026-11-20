import { describe, expect, it } from "vitest";
import { compactMoney, labelEvery, nearestIndex, niceTicks } from "./charts";

describe("charts", () => {
  it("steps the axis in round numbers from zero", () => {
    expect(niceTicks(47560)).toEqual([0, 20000, 40000, 60000]);
    expect(niceTicks(900)).toEqual([0, 250, 500, 750, 1000]);
    expect(niceTicks(100)).toEqual([0, 25, 50, 75, 100]);
    expect(niceTicks(0)).toEqual([0]);
  });

  it("writes axis money short", () => {
    expect(compactMoney(47560)).toBe("S/ 476");
    expect(compactMoney(150000)).toBe("S/ 1.5 mil");
    expect(compactMoney(12500000)).toBe("S/ 125 mil");
  });

  it("thins labels that would collide", () => {
    expect(labelEvery(31, 600, 40)).toBe(3);
    expect(labelEvery(7, 600, 40)).toBe(1);
  });

  it("snaps the pointer to the nearest point", () => {
    expect(nearestIndex(0, 7, 600)).toBe(0);
    expect(nearestIndex(260, 7, 600)).toBe(3);
    expect(nearestIndex(9999, 7, 600)).toBe(6);
  });
});

describe("smooth lines", () => {
  it("stays flat where the data is flat and never dips below a zero run", async () => {
    const { smoothPath } = await import("./charts");
    const path = smoothPath([
      { x: 0, y: 100 },
      { x: 10, y: 100 },
      { x: 20, y: 0 },
      { x: 30, y: 100 },
    ]);
    expect(path.startsWith("M0.0,100.0 C3.3,100.0 6.7,100.0 10.0,100.0")).toBe(true);
    const ys = [...path.matchAll(/,(-?\d+\.\d)/g)].map((match) => Number(match[1]));
    expect(Math.max(...ys)).toBeLessThanOrEqual(100);
    expect(Math.min(...ys)).toBeGreaterThanOrEqual(0);
  });

  it("ends sentences once", async () => {
    const { sentence } = await import("./charts");
    expect(sentence("Se vende más a las 8 p. m.")).toBe("Se vende más a las 8 p. m.");
    expect(sentence("El mejor día fue el lunes")).toBe("El mejor día fue el lunes.");
  });
});
