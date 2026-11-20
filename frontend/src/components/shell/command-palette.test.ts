import { describe, expect, it } from "vitest";
import { matches, rank } from "./command-palette";

const sell = { label: "Ir a Vender", group: "Operación", keywords: "mostrador cobrar caja" };
const cash = { label: "Ir a Caja", group: "Operación", keywords: "efectivo abrir cerrar" };
const dark = { label: "Usar tema oscuro", group: "Apariencia", keywords: "noche negro" };

describe("command palette", () => {
  it("ignores accents, case and word order", () => {
    expect(matches(dark, "OSCURO tema")).toBe(true);
    expect(matches({ label: "Ir a Operación", group: "", keywords: "" }, "operacion")).toBe(true);
    expect(matches(cash, "caja fiado")).toBe(false);
  });

  it("puts screens named like the search first", () => {
    expect(rank([sell, cash], "caja")).toEqual([cash, sell]);
    expect(rank([sell, cash], "cobrar")).toEqual([sell]);
  });
});
