import { describe, expect, it } from "vitest";
import { chooseActiveBusiness } from "./active-business";

const store = { id: "store" };
const pharmacy = { id: "pharmacy" };

describe("chooseActiveBusiness", () => {
  it("uses the remembered business", () => {
    expect(chooseActiveBusiness([store, pharmacy], "pharmacy")).toBe(pharmacy);
  });

  it("starts with the first business when nothing is remembered", () => {
    expect(chooseActiveBusiness([store, pharmacy], null)).toBe(store);
  });

  it("ignores a business the person no longer belongs to", () => {
    expect(chooseActiveBusiness([store, pharmacy], "closed")).toBe(store);
  });

  it("returns nothing for a person without businesses", () => {
    expect(chooseActiveBusiness([], "store")).toBeNull();
  });
});
