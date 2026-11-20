import { describe, expect, it } from "vitest";
import { decodeSheet, importTemplate, IMPORT_COLUMNS } from "./product-import";

describe("product import", () => {
  it("offers a template that Excel in Spanish opens with its accents", () => {
    const template = importTemplate();
    expect(template.startsWith("﻿")).toBe(true);
    expect(template.split("\r\n")[0]).toBe("﻿" + IMPORT_COLUMNS.join(";"));
    expect(template).toContain("4,50");
  });

  it("reads a sheet saved as UTF-8 or as the older Windows format", () => {
    const utf8 = new TextEncoder().encode("Nombre;Precio\nAzúcar;4").buffer as ArrayBuffer;
    expect(decodeSheet(utf8)).toContain("Azúcar");
    const windows = new Uint8Array([0x41, 0x7a, 0xfa, 0x63, 0x61, 0x72]).buffer;
    expect(decodeSheet(windows)).toBe("Azúcar");
  });
});
