import { describe, expect, it } from "vitest";
import { clock, dayLabel, hourMarks, placement, reminderText, shiftDay } from "./appointments";

describe("agenda", () => {
  it("reads times and moves days", () => {
    expect(clock("2026-11-23T10:30:00")).toBe("10:30");
    expect(clock("09:15:00")).toBe("09:15");
    expect(shiftDay("2026-11-30", 1)).toBe("2026-12-01");
    expect(dayLabel("2026-11-23")).toBe("Lunes, 23 de noviembre");
  });

  it("places a block inside the open hours", () => {
    expect(placement("2026-11-23T10:00:00", "2026-11-23T11:00:00", "09:00:00", "13:00:00")).toEqual({ top: 25, height: 25 });
    // A block past closing is cut at the edge.
    expect(placement("2026-11-23T12:30:00", "2026-11-23T13:30:00", "09:00:00", "13:00:00").height).toBeCloseTo(12.5);
    expect(hourMarks("09:30:00", "12:00:00")).toEqual(["10:00", "11:00", "12:00"]);
  });

  it("writes the reminder in plain words", () => {
    const text = reminderText(
      { customerName: "Pedro Ramos", startsAt: "2026-11-23T10:00:00", staffName: "Luis Quispe", services: [{ name: "Corte clásico" }, { name: "Barba" }] },
      "Barbería Don Lucho",
    );
    expect(text).toBe(
      "Hola Pedro, te recordamos tu cita en Barbería Don Lucho el lunes, 23 de noviembre a las 10:00 con Luis para corte clásico y barba. Si no puedes venir, avísanos por aquí. ¡Te esperamos!",
    );
  });
});
