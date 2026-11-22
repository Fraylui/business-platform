import { describe, expect, it } from "vitest";
import { dueText, periodName, rateText, shiftPeriod } from "./tax-month";

describe("tax month", () => {
  it("names and moves months", () => {
    expect(periodName("2026-10")).toBe("octubre de 2026");
    expect(shiftPeriod("2026-01", -1)).toBe("2025-12");
    expect(shiftPeriod("2026-12", 1)).toBe("2027-01");
  });

  it("says when the return is due and how loudly", () => {
    expect(dueText("2026-10", "2026-11-18", 10)).toEqual({ text: "La declaración de octubre vence el miércoles, 18 de noviembre (en 10 días).", tone: "calm" });
    expect(dueText("2026-10", "2026-11-18", 1).tone).toBe("soon");
    expect(dueText("2026-10", "2026-11-18", 1).text).toContain("mañana");
    expect(dueText("2026-10", "2026-11-18", 0).text).toBe("La declaración de octubre vence hoy.");
    expect(dueText("2026-10", "2026-11-18", -4).tone).toBe("late");
    expect(dueText("2027-01", null, null)).toEqual({ text: "SUNAT aún no publica la fecha para declarar enero.", tone: "unknown" });
  });

  it("writes rates the Peruvian way", () => {
    expect(rateText(100)).toBe("1 %");
    expect(rateText(150)).toBe("1.5 %");
  });
});
