import { describe, expect, it } from "vitest";
import { parsePercent, periodRange, previousPeriod, ruleText } from "./commissions";

describe("commissions", () => {
  it("finds the current period", () => {
    expect(periodRange("DAY", "2026-11-19")).toEqual({ from: "2026-11-19", to: "2026-11-19", label: "Hoy" });
    expect(periodRange("WEEK", "2026-11-19")).toEqual({ from: "2026-11-16", to: "2026-11-22", label: "Semana del 16 nov" });
    expect(periodRange("WEEK", "2026-11-16").from).toBe("2026-11-16");
    expect(periodRange("WEEK", "2026-11-22").from).toBe("2026-11-16");
    expect(periodRange("FORTNIGHT", "2026-11-19")).toEqual({ from: "2026-11-16", to: "2026-11-30", label: "16 al 30 de nov" });
    expect(periodRange("FORTNIGHT", "2026-02-03").to).toBe("2026-02-15");
    expect(periodRange("MONTH", "2026-02-10")).toEqual({ from: "2026-02-01", to: "2026-02-28", label: "Mes de feb" });
  });

  it("steps back to the previous period", () => {
    expect(periodRange("WEEK", previousPeriod("2026-11-16")).from).toBe("2026-11-09");
    expect(periodRange("MONTH", previousPeriod("2026-01-01")).from).toBe("2025-12-01");
  });

  it("reads rules in the business's words", () => {
    expect(ruleText({ kind: "PERCENT", percent: 40 })).toBe("40 % de lo cobrado");
    expect(ruleText({ kind: "PERCENT", percent: 12.5 }, "LIST")).toBe("12,5 % del precio normal");
    expect(ruleText({ kind: "FIXED", amountCents: 500 })).toBe("S/ 5.00 por unidad");
  });

  it("accepts only sensible percentages", () => {
    expect(parsePercent("40")).toBe(40);
    expect(parsePercent("12,5")).toBe(12.5);
    expect(parsePercent("0")).toBeNull();
    expect(parsePercent("120")).toBeNull();
    expect(parsePercent("1.234")).toBeNull();
  });
});
