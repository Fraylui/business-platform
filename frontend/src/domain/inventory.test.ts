import { describe, expect, it } from "vitest";
import { centsToText, expiryState, formatDate, formatStock, parseSerials, thousandthsToText, toCents, toThousandths, totalCost, withAlternative } from "./inventory";

describe("reading typed numbers", () => {
  it("accepts comma or point", () => {
    expect(toThousandths("1,5")).toBe(1500);
    expect(toThousandths("0.25")).toBe(250);
    expect(toCents("4,20")).toBe(420);
  });

  it("does not lose cents to floating point", () => {
    expect(toCents("19.99")).toBe(1999);
    expect(toCents("1.1")).toBe(110);
  });

  it("rejects what is not a valid amount", () => {
    expect(toThousandths("abc")).toBeNull();
    expect(toThousandths("1,2345")).toBeNull();
    expect(toCents("-5")).toBeNull();
    expect(toCents("")).toBeNull();
  });
});

describe("showing quantities", () => {
  it("removes needless zeros", () => {
    expect(formatStock(12000, "UNIT")).toBe("12 und.");
    expect(formatStock(1500, "KILOGRAM")).toBe("1,5 kg");
    expect(formatStock(0, "LITER")).toBe("0 L");
    expect(formatStock(10000, "METER")).toBe("10 m");
  });

  it("returns the text a person can edit", () => {
    expect(thousandthsToText(250)).toBe("0.25");
    expect(thousandthsToText(100000)).toBe("100");
    expect(centsToText(420)).toBe("4.20");
  });

  it("writes dates the way they are read in Peru", () => {
    expect(formatDate("2027-09-05")).toBe("5 set. 2027");
  });
});

describe("expiry", () => {
  it("separates expired, close and distant products", () => {
    expect(expiryState("2026-11-17", "2026-11-18", 90)).toBe("expired");
    expect(expiryState("2026-11-18", "2026-11-18", 90)).toBe("soon");
    expect(expiryState("2027-02-16", "2026-11-18", 90)).toBe("soon");
    expect(expiryState("2027-02-17", "2026-11-18", 90)).toBe("ok");
    expect(expiryState(null, "2026-11-18", 90)).toBe("none");
  });
});

describe("entries", () => {
  it("reads serial numbers however they arrive", () => {
    expect(parseSerials("111\n222, 333;444 111")).toEqual(["111", "222", "333", "444"]);
  });

  it("calculates the cost of fractions", () => {
    expect(totalCost(350, 250)).toBe(88);
    expect(totalCost(350, 10000)).toBe(3500);
  });
});

describe("alternatives", () => {
  const product = (id: string) => ({ id, name: id });

  it("never offers the product itself or repeats one", () => {
    const chosen = withAlternative([product("laive")], product("laive"), "gloria");
    expect(chosen).toHaveLength(1);
    expect(withAlternative(chosen, product("gloria"), "gloria")).toBe(chosen);
    expect(withAlternative(chosen, product("bonle"), "gloria").map((item) => item.id)).toEqual(["laive", "bonle"]);
  });

  it("stops at five", () => {
    const five = ["a", "b", "c", "d", "e"].map(product);
    expect(withAlternative(five, product("f"), "x")).toBe(five);
  });
});
