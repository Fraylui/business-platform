import { describe, expect, it } from "vitest";
import { groupUnregistered } from "./unregistered";
import type { UnregisteredItem } from "@/lib/api";

function sold(lineId: string, name: string, soldAt: string, unitPriceCents = 350, soldByName = "Ana Quispe"): UnregisteredItem {
  return { lineId, saleId: `s-${lineId}`, saleCode: "CI-00000001", name, quantity: 1000, unitPriceCents, soldAt, soldByName };
}

describe("items sold before being registered", () => {
  it("joins the same item, whatever the spaces or capitals, and keeps the latest price", () => {
    const groups = groupUnregistered([
      sold("1", "Pelota chica", "2026-11-18T10:00:00Z", 300),
      sold("2", "pelota  CHICA", "2026-11-19T10:00:00Z", 350, "Luis Tineo"),
      sold("3", "Vela", "2026-11-17T10:00:00Z"),
    ]);

    expect(groups).toHaveLength(2);
    expect(groups[0]).toMatchObject({ name: "pelota CHICA", quantity: 2000, lastPriceCents: 350, sellers: ["Luis Tineo", "Ana Quispe"] });
    expect(groups[0].lineIds).toEqual(["2", "1"]);
    expect(groups[1].name).toBe("Vela");
  });

  it("returns nothing when everything is registered", () => {
    expect(groupUnregistered([])).toEqual([]);
  });
});
