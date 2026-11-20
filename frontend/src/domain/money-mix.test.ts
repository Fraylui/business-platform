import { describe, expect, it } from "vitest";
import { mixShares } from "./money-mix";

describe("money mix", () => {
  it("splits the total by payment method in a fixed order", () => {
    expect(
      mixShares([
        { method: "YAPE", amountCents: 2500 },
        { method: "CASH", amountCents: 5000 },
        { method: "CASH", amountCents: 2500 },
      ]),
    ).toEqual([
      { method: "CASH", amountCents: 7500, percent: 75 },
      { method: "YAPE", amountCents: 2500, percent: 25 },
    ]);
  });

  it("leaves out methods with nothing and an empty day", () => {
    expect(mixShares([{ method: "CARD", amountCents: 0 }])).toEqual([]);
    expect(mixShares([])).toEqual([]);
  });
});
