import { describe, expect, it } from "vitest";
import { greeting, hourInPeru, runningTotals, seesOverview } from "./home";

describe("home", () => {
  it("sends who reads the numbers to the overview and who only sells to the counter", () => {
    expect(seesOverview({ owner: true, permissions: {} })).toBe(true);
    expect(seesOverview({ owner: false, permissions: { REPORT_VIEW: "OWN" } })).toBe(true);
    expect(seesOverview({ owner: false, permissions: { SALES_SELL: "OWN" } })).toBe(false);
  });

  it("greets by the hour", () => {
    expect(greeting(7)).toBe("Buenos días");
    expect(greeting(12)).toBe("Buenas tardes");
    expect(greeting(19)).toBe("Buenas noches");
  });

  it("reads the hour in Peru", () => {
    expect(hourInPeru(new Date("2026-11-20T15:30:00Z"))).toBe(10);
    expect(hourInPeru(new Date("2026-11-21T04:59:00Z"))).toBe(23);
  });

  it("adds the hours up to now", () => {
    const hours = [
      { hour: 10, totalCents: 500 },
      { hour: 8, totalCents: 200 },
      { hour: 9, totalCents: 0 },
      { hour: 11, totalCents: 900 },
    ];
    expect(runningTotals(hours, 10)).toEqual([200, 200, 700]);
  });
});
