import { describe, expect, it } from "vitest";
import { filterCategories, groupCategories, type CategoryOption } from "./categories";

const pharmacy: CategoryOption = { code: "pharmacy", group: "Salud", name: "Botica o farmacia", keywords: ["medicinas", "pastillas"] };
const hardware: CategoryOption = { code: "hardware-store", group: "Comercio", name: "Ferretería", keywords: ["clavos", "pintura"] };
const bookstore: CategoryOption = { code: "bookstore", group: "Comercio", name: "Librería o papelería", keywords: ["útiles"] };
const all = [hardware, bookstore, pharmacy];

describe("filterCategories", () => {
  it("returns everything when nothing is typed", () => {
    expect(filterCategories(all, "   ")).toEqual(all);
  });

  it("ignores accents and capital letters", () => {
    expect(filterCategories(all, "FERRETERIA")).toEqual([hardware]);
  });

  it("finds a category by the everyday words people use", () => {
    expect(filterCategories(all, "pastillas")).toEqual([pharmacy]);
  });

  it("requires every typed word to match", () => {
    expect(filterCategories(all, "comercio utiles")).toEqual([bookstore]);
  });

  it("returns nothing when no category matches", () => {
    expect(filterCategories(all, "avión")).toEqual([]);
  });
});

describe("groupCategories", () => {
  it("keeps the order given by the server", () => {
    expect(groupCategories(all)).toEqual([
      { group: "Comercio", categories: [hardware, bookstore] },
      { group: "Salud", categories: [pharmacy] },
    ]);
  });
});
