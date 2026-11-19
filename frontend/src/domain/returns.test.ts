import { describe, expect, it } from "vitest";
import { canVoid, returnableUnits, returnPreview } from "./returns";
import type { Sale } from "@/lib/api";

function sale(overrides: Partial<Sale> = {}): Sale {
  return {
    id: "s1",
    code: "CI-00000001",
    soldAt: "2026-11-19T15:00:00Z",
    totalCents: 3000,
    payment: { method: "CASH", amountCents: 3000 },
    lines: [{ id: "l1", quantity: 3000, totalCents: 3000 }],
    returns: [],
    ...overrides,
  } as unknown as Sale;
}

describe("returns", () => {
  it("never offers more than what is left of each line", () => {
    const partly = sale({ returns: [{ creditCents: 0, lines: [{ saleLineId: "l1", quantity: 1000 }] }] } as unknown as Partial<Sale>);
    expect(returnableUnits(partly).get("l1")).toBe(2);
    expect(returnableUnits(sale()).get("l1")).toBe(3);
  });

  it("voids only the same day and only an untouched sale", () => {
    expect(canVoid(sale(), "2026-11-19")).toBe(true);
    expect(canVoid(sale(), "2026-11-20")).toBe(false);
    expect(canVoid(sale({ returns: [{ creditCents: 0, lines: [] }] } as unknown as Partial<Sale>), "2026-11-19")).toBe(false);
  });

  it("takes what was lent off the debt before giving money back", () => {
    const owed = sale({ credit: { amountCents: 1500 } } as unknown as Partial<Sale>);
    expect(returnPreview(owed, new Map([["l1", 1]]))).toEqual({ totalCents: 1000, creditCents: 1000, refundCents: 0 });
    expect(returnPreview(owed, new Map([["l1", 2]]))).toEqual({ totalCents: 2000, creditCents: 1500, refundCents: 500 });
    expect(returnPreview(sale(), new Map([["l1", 3]]))).toEqual({ totalCents: 3000, creditCents: 0, refundCents: 3000 });
  });
});
