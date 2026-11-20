import { describe, expect, it } from "vitest";
import { ALERT_KINDS, hourText, keyBytes } from "./alerts";

describe("alerts", () => {
  it("names every alert once", () => {
    expect(new Set(ALERT_KINDS.map((item) => item.kind)).size).toBe(8);
  });

  it("turns the server key into bytes", () => {
    expect(Array.from(keyBytes("AQID_-8"))).toEqual([1, 2, 3, 255, 239]);
  });

  it("writes the hour of the daily summary", () => {
    expect(hourText(9)).toBe("09:00");
    expect(hourText(21)).toBe("21:00");
  });
});
