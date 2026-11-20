import { describe, expect, it } from "vitest";
import { ACCENT_ORDER, accentStyle, isAccent } from "./appearance";

describe("appearance", () => {
  it("leaves the platform color to the stylesheet", () => {
    expect(accentStyle("PLATFORM")).toEqual({});
  });

  it("paints a chosen color from its hue and strength", () => {
    expect(accentStyle("BLUE")).toEqual({ "--accent-h": "258", "--accent-c": "0.17" });
  });

  it("offers the platform color first", () => {
    expect(ACCENT_ORDER[0]).toBe("PLATFORM");
    expect(ACCENT_ORDER).toHaveLength(10);
  });

  it("accepts only known colors from storage", () => {
    expect(isAccent("TEAL")).toBe(true);
    expect(isAccent("#ff0000")).toBe(false);
    expect(isAccent(null)).toBe(false);
  });
});
