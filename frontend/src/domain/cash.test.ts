import { describe, expect, it } from "vitest";
import { differenceText, modeLabel, salesRows } from "./cash";

describe("cash", () => {
  it("says whether the count is short, over or exact", () => {
    expect(differenceText(0)).toEqual({ text: "Cuadra exacto", tone: "ok" });
    expect(differenceText(-250)).toEqual({ text: "Falta S/ 2.50", tone: "short" });
    expect(differenceText(1000)).toEqual({ text: "Sobra S/ 10.00", tone: "over" });
  });

  it("lists every payment method in counter order", () => {
    const rows = salesRows([
      { method: "YAPE", amountCents: 500 },
      { method: "CASH", amountCents: 1200 },
    ]);
    expect(rows.map((row) => row.method)).toEqual(["CASH", "YAPE", "PLIN", "TRANSFER", "CARD"]);
    expect(rows[0].amountCents).toBe(1200);
    expect(rows[2].amountCents).toBe(0);
  });

  it("names each mode plainly", () => {
    expect(modeLabel("INCOME_ONLY")).toBe("Solo ingresos");
    expect(modeLabel("PER_USER")).toBe("Caja por turno");
  });
});
