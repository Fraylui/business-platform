import { describe, expect, it } from "vitest";
import { asEan13, barcodeModules, CODE128, code128Modules, ean13Modules, gs1CheckDigit } from "./barcode";

describe("barcodes", () => {
  it("checks GS1 digits", () => {
    expect(gs1CheckDigit("400638133393")).toBe(1);
    expect(asEan13("4006381333931")).toBe("4006381333931");
    expect(asEan13("4006381333932")).toBeNull();
    expect(asEan13("036000291452")).toBe("0036000291452");
  });

  it("draws an EAN-13 in 95 modules with its guards", () => {
    const modules = ean13Modules("2000000000015");
    expect(modules).toHaveLength(95);
    expect(modules.startsWith("101")).toBe(true);
    expect(modules.slice(45, 50)).toBe("01010");
    expect(modules.endsWith("101")).toBe(true);
  });

  it("has a full Code 128 table where every symbol is 11 modules wide", () => {
    expect(CODE128).toHaveLength(107);
    CODE128.slice(0, 106).forEach((widths) => expect([...widths].reduce((sum, width) => sum + Number(width), 0)).toBe(11));
    expect(new Set(CODE128).size).toBe(107);
  });

  it("encodes text as Code 128 with start, check and stop", () => {
    const modules = code128Modules("PJJ123C");
    // Start + 7 characters + check = 9 symbols of 11, plus a 13-module stop.
    expect(modules).toHaveLength(9 * 11 + 13);
    expect(code128Modules("ñ")).toBeNull();
  });

  it("picks EAN-13 for retail numbers and Code 128 for the rest", () => {
    expect(barcodeModules("2000000000015")?.kind).toBe("EAN13");
    expect(barcodeModules("POLO-M-BL")?.kind).toBe("CODE128");
  });
});
