import { describe, expect, it } from "vitest";
import { canQuote, nextAction, quoteMessage, readyMessage, stepIndex } from "./work-orders";

const order = (overrides: Partial<Parameters<typeof nextAction>[0]> = {}) => ({
  status: "RECEIVED" as const,
  pendingCount: 0,
  approvedCents: 0,
  items: [] as { decision: string }[],
  ...overrides,
});

describe("work orders", () => {
  it("always shows one clear next step", () => {
    expect(nextAction(order())).toBe("QUOTE");
    expect(nextAction(order({ status: "QUOTED", items: [{ decision: "PENDING" }], pendingCount: 1 }))).toBe("ASK");
    expect(nextAction(order({ status: "QUOTED", items: [{ decision: "DECLINED" }] }))).toBe("QUOTE");
    expect(nextAction(order({ status: "QUOTED", items: [{ decision: "APPROVED" }], approvedCents: 3000 }))).toBe("START");
    expect(nextAction(order({ status: "IN_PROGRESS", items: [{ decision: "APPROVED" }], approvedCents: 3000 }))).toBe("FINISH");
    expect(nextAction(order({ status: "READY", items: [{ decision: "APPROVED" }], approvedCents: 3000 }))).toBe("CHARGE");
    expect(nextAction(order({ status: "DELIVERED" }))).toBeNull();
  });

  it("places each status on the workshop's path", () => {
    expect(stepIndex("RECEIVED")).toBe(0);
    expect(stepIndex("READY")).toBe(3);
    expect(stepIndex("CANCELLED")).toBe(-1);
  });

  it("quotes only what can leave the shelf without extra checks", () => {
    expect(canQuote({ availability: "AVAILABLE", tracking: "NONE", requiresPrescription: false })).toBe(true);
    expect(canQuote({ availability: "SERVICE", tracking: "NONE", requiresPrescription: false })).toBe(true);
    expect(canQuote({ availability: "AVAILABLE", tracking: "SERIAL", requiresPrescription: false })).toBe(false);
    expect(canQuote({ availability: "EXPIRED", tracking: "LOT", requiresPrescription: false })).toBe(false);
  });

  it("writes friendly WhatsApp messages", () => {
    expect(readyMessage("Pedro Huamán", "Moto Honda CB190", 7000, "Taller Rojas")).toBe(
      "Hola Pedro, tu Moto Honda CB190 ya está listo en Taller Rojas. Total a pagar: S/ 70.00. ¡Te esperamos!",
    );
    expect(quoteMessage("Pedro", "moto", [{ productName: "Aceite", totalCents: 4000 }], "Taller")).toContain("Total: S/ 40.00");
  });
});
