import { describe, expect, it } from "vitest";
import type { OrderLine } from "@/lib/api";
import { addDish, chargeableIds, draftTotal, elapsedLabel, minutesSince, selectionTotal, servedLines, tableStatusLabel } from "./food";

function line(id: string, overrides: Partial<OrderLine> = {}): OrderLine {
  return {
    id,
    round: 1,
    productId: `p-${id}`,
    variantId: "v",
    presentationId: "pr",
    name: `Plato ${id}`,
    quantity: 1000,
    unitPriceCents: 1500,
    totalCents: 1500,
    status: "OPEN",
    kitchenStatus: "PENDING",
    stockTaken: false,
    ...overrides,
  } as OrderLine;
}

describe("tables", () => {
  it("says each state in words", () => {
    expect(tableStatusLabel("FREE")).toBe("Libre");
    expect(tableStatusLabel("TO_CHARGE")).toBe("Por cobrar");
  });

  it("counts whole minutes and never goes below zero", () => {
    const now = Date.parse("2026-12-01T13:00:00Z");
    expect(minutesSince("2026-12-01T12:35:30Z", now)).toBe(24);
    expect(minutesSince("2026-12-01T13:01:00Z", now)).toBe(0);
    expect(elapsedLabel(24)).toBe("24 min");
    expect(elapsedLabel(60)).toBe("1 h");
    expect(elapsedLabel(95)).toBe("1 h 35 min");
  });
});

describe("orders", () => {
  it("shows a menu's options under it", () => {
    const served = servedLines([line("menu"), line("soup", { parentLineId: "menu", unitPriceCents: 0, totalCents: 0 }), line("soda")]);
    expect(served.map((item) => item.line.id)).toEqual(["menu", "soda"]);
    expect(served[0].choices.map((item) => item.id)).toEqual(["soup"]);
  });

  it("charges only open dishes, never a menu's options on their own", () => {
    const lines = [line("a"), line("b", { status: "CHARGED" }), line("c", { totalCents: 300 }), line("d", { parentLineId: "a", totalCents: 0 })];
    expect(chargeableIds(lines)).toEqual(["a", "c"]);
    expect(selectionTotal(lines, new Set(["a", "b", "c", "d"]))).toBe(1800);
  });

  it("adds the same plain dish to one line and keeps notes apart", () => {
    const chicken = { productId: "pollo", name: "1/4 pollo", priceCents: 1500, note: "", choices: [], choiceNames: [] };
    let draft = addDish([], chicken);
    draft = addDish(draft, chicken);
    draft = addDish(draft, { ...chicken, note: "sin ají" });
    expect(draft).toHaveLength(2);
    expect(draft[0].quantity).toBe(2000);
    expect(draftTotal(draft)).toBe(4500);
  });
});
