import { describe, expect, it } from "vitest";
import { daysOwed, owedLabel, paymentProblem, reminderText, whatsappLink } from "./customers";

describe("customer credit", () => {
  it("counts the days of a debt in Lima", () => {
    const now = new Date("2026-11-19T15:00:00Z");
    expect(daysOwed("2026-11-19T06:00:00Z", now)).toBe(0);
    expect(daysOwed("2026-11-16T20:00:00Z", now)).toBe(3);
    expect(daysOwed(null, now)).toBeNull();
    expect(owedLabel(0)).toBe("Debe desde hoy");
    expect(owedLabel(1)).toBe("Debe desde ayer");
    expect(owedLabel(12)).toBe("Debe desde hace 12 días");
  });

  it("writes a reminder with the balance and never asks for interest", () => {
    const text = reminderText("Rosa Quispe", 1750, "2026-11-10T15:00:00Z", "Bodega Doña Rosa");
    expect(text).toContain("Hola, Rosa Quispe.");
    expect(text).toContain("S/ 17.50");
    expect(text).toContain("desde el 10 de noviembre");
    expect(text).not.toMatch(/inter[eé]s|mora|recargo/i);
  });

  it("opens WhatsApp with the Peruvian code and the message ready", () => {
    expect(whatsappLink("987654321", "Hola, Rosa")).toBe("https://wa.me/51987654321?text=Hola%2C%20Rosa");
  });

  it("never accepts a payment above the debt", () => {
    expect(paymentProblem(500, 1000)).toBeNull();
    expect(paymentProblem(1000, 1000)).toBeNull();
    expect(paymentProblem(0, 1000)).toBe("Escribe cuánto paga.");
    expect(paymentProblem(null, 1000)).toBe("Escribe cuánto paga.");
    expect(paymentProblem(1500, 1000)).toBe("No puede pagar más de lo que debe (S/ 10.00).");
  });
});
