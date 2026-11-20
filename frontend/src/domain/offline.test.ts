import { describe, expect, it } from "vitest";
import { ApiError, type SaleItem } from "../lib/api";
import { isUnreachable, newDeviceCode, offlineRef, queueSummary, searchSnapshot } from "./offline";

const item = (name: string, extra: Partial<SaleItem> = {}): SaleItem =>
  ({
    id: name,
    name,
    brand: "",
    lineName: "",
    compatibility: "",
    presentations: [{ id: `${name}-p`, name: "Unidad", factor: 1000, priceCents: 100, barcode: "" }],
    variants: [],
    ...extra,
  }) as unknown as SaleItem;

describe("offline", () => {
  it("tells a lost connection apart from a refused request", () => {
    expect(isUnreachable(new ApiError(0, "OFFLINE", "x"))).toBe(true);
    expect(isUnreachable(new ApiError(503, "REQUEST_FAILED", "x"))).toBe(true);
    expect(isUnreachable(new ApiError(409, "PRICE_CHANGED", "x"))).toBe(false);
    expect(isUnreachable(new Error("x"))).toBe(false);
  });

  it("numbers the tickets of each device", () => {
    expect(offlineRef("4F2A", 3)).toBe("SN-4F2A-0003");
    expect(newDeviceCode(() => 0)).toBe("AAAAAAAA");
    expect(newDeviceCode()).toMatch(/^[A-Z2-9]{8}$/);
  });

  it("finds products like the server does", () => {
    const items = [
      item("Leche Gloria azul", { brand: "Gloria" }),
      item("Arroz Costeño 5 kg"),
      item("Galletas de leche"),
      item("Aceite", { presentations: [{ id: "a", name: "Unidad", factor: 1000, priceCents: 900, barcode: "7750001" }] } as Partial<SaleItem>),
    ];
    expect(searchSnapshot(items, "leche").map((found) => found.name)).toEqual(["Leche Gloria azul", "Galletas de leche"]);
    expect(searchSnapshot(items, "costeno").map((found) => found.name)).toEqual(["Arroz Costeño 5 kg"]);
    expect(searchSnapshot(items, "7750001").map((found) => found.name)).toEqual(["Aceite"]);
    expect(searchSnapshot(items, "gloria leche")).toHaveLength(1);
    expect(searchSnapshot(items, "", { brand: "gloria" })).toHaveLength(1);
  });

  it("counts what waits on the device", () => {
    const now = new Date("2026-11-20T12:00:00Z");
    expect(
      queueSummary(
        [
          { soldAt: "2026-11-20T11:00:00Z", failure: null },
          { soldAt: "2026-11-16T11:00:00Z", failure: null },
          { soldAt: "2026-11-20T10:00:00Z", failure: "Precio inválido" },
        ],
        now,
      ),
    ).toEqual({ pending: 2, failed: 1, overdue: 1 });
  });
});
