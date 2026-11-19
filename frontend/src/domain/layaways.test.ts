import { describe, expect, it } from "vitest";
import type { CounterLine } from "./counter";
import { addDays, daysBetween, holdBlocker, layawayDue, mainMethod, paidShare } from "./layaways";

function line(overrides: Partial<CounterLine["item"]> = {}, misc = false): CounterLine {
  return { misc, item: { name: "Polo", service: false, requiresPrescription: false, ...overrides } } as unknown as CounterLine;
}

describe("layaways", () => {
  it("holds only registered goods", () => {
    expect(holdBlocker([])).toBe("Agrega los productos que se separan.");
    expect(holdBlocker([line()])).toBeNull();
    expect(holdBlocker([line(), line({ name: "Corte", service: true })])).toBe("Corte no se puede separar.");
    expect(holdBlocker([line({ name: "Amoxicilina", requiresPrescription: true })])).toBe("Amoxicilina no se puede separar.");
    expect(holdBlocker([line({ name: "Bolsa" }, true)])).toBe("Bolsa no se puede separar.");
  });

  it("counts calendar days across months", () => {
    expect(addDays("2026-11-19", 30)).toBe("2026-12-19");
    expect(daysBetween("2026-11-19", "2026-12-19")).toBe(30);
    expect(layawayDue("2026-11-19", "2026-11-19")).toBe("Vence hoy");
    expect(layawayDue("2026-11-19", "2026-11-17")).toBe("Venció hace 2 días");
  });

  it("shows how much is paid and how it was mostly paid", () => {
    expect(paidShare(2000, 500)).toBe(25);
    expect(paidShare(2000, 2500)).toBe(100);
    expect(
      mainMethod([
        { method: "CASH", amountCents: 500 },
        { method: "YAPE", amountCents: 1500 },
      ]),
    ).toBe("YAPE");
    expect(
      mainMethod([
        { method: "CASH", amountCents: 500 },
        { method: "YAPE", amountCents: 500 },
      ]),
    ).toBe("CASH");
    expect(mainMethod([])).toBeNull();
  });
});
