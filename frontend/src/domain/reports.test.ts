import { describe, expect, it } from "vitest";
import { barShares, busiestHours, changeText, hourLabel, hourWindow } from "./reports";

const hours = (values: Record<number, number>) => Array.from({ length: 24 }, (_, hour) => ({ hour, totalCents: values[hour] ?? 0 }));

describe("reports", () => {
  it("says how a figure moved in plain words", () => {
    expect(changeText(1500, 1000, "ayer")).toEqual({ text: "50 % más que ayer", tone: "up" });
    expect(changeText(500, 1000, "ayer")).toEqual({ text: "50 % menos que ayer", tone: "down" });
    expect(changeText(1000, 0, "ayer")).toEqual({ text: "Sin datos de ayer para comparar", tone: "same" });
    expect(changeText(0, 0, "ayer").tone).toBe("same");
  });

  it("draws bars against the largest one", () => {
    expect(barShares([500, 1000, 0])).toEqual([50, 100, 0]);
    expect(barShares([1, 1000])).toEqual([2, 100]);
    expect(barShares([0, 0])).toEqual([0, 0]);
  });

  it("finds the busiest hours and a sensible window", () => {
    expect(busiestHours(hours({ 9: 100, 13: 500, 19: 400, 20: 50 }))).toEqual([9, 13, 19]);
    expect(hourLabel(0)).toBe("12 a. m.");
    expect(hourLabel(13)).toBe("1 p. m.");
    const window = hourWindow(hours({ 10: 100, 11: 200 }));
    expect(window.length).toBe(8);
    expect(window[0].hour).toBeLessThanOrEqual(10);
    expect(hourWindow(hours({}))[0].hour).toBe(8);
  });
});
