import { describe, expect, it } from "vitest";
import { lastsFor, orderAmount, orderMessage } from "./reorder";

const milk = { name: "Leche Gloria", unit: "UNIT", suggested: 5000, presentationName: "Caja x12", presentationFactor: 12000, presentations: 1 };
const rice = { name: "Arroz Costeño", unit: "KILOGRAM", suggested: 2500, presentationName: null, presentationFactor: 1000, presentations: 3 };

describe("reorder", () => {
  it("asks for packs when bought by the pack, units otherwise", () => {
    expect(orderAmount(milk)).toBe("1 × Caja x12");
    expect(orderAmount(rice)).toBe("3 kg");
  });

  it("writes an order ready to send", () => {
    expect(orderMessage("Andina", "Bodega Rosita", [milk, rice])).toBe(
      "Hola, Andina. Para Bodega Rosita quisiera pedir:\n• 1 × Caja x12 de Leche Gloria\n• 3 kg de Arroz Costeño\nGracias.",
    );
    expect(orderMessage(null, "Bodega Rosita", [milk]).startsWith("Hola. Para Bodega Rosita")).toBe(true);
  });

  it("says how long the stock lasts", () => {
    expect(lastsFor(null)).toBe("No se vendió en cuatro semanas");
    expect(lastsFor(0)).toBe("Se acaba hoy");
    expect(lastsFor(1)).toBe("Alcanza para 1 día");
    expect(lastsFor(20)).toBe("Alcanza para 20 días");
  });
});
