/** The columns of the product sheet, in the order the server reads them. Only Nombre and Precio are required. */
export const IMPORT_COLUMNS = ["Nombre", "Marca", "Línea", "Unidad", "Precio", "Código de barras", "Stock inicial", "Costo unitario", "Stock mínimo"];

/**
 * The template a business downloads and fills in Excel. It uses a semicolon and a decimal comma, as Excel in Spanish
 * does, and starts with a byte-order mark so the accents open correctly.
 */
export function importTemplate(): string {
  const rows = [
    IMPORT_COLUMNS,
    ["Leche Gloria azul 400 g", "Gloria", "Lácteos", "und", "4,50", '="7751271000123"', "24", "3,20", "6"],
    ["Arroz extra", "Costeño", "Abarrotes", "kg", "4,20", "", "50", "3,10", "10"],
  ];
  return "﻿" + rows.map((row) => row.join(";")).join("\r\n") + "\r\n";
}

/**
 * The text of the file as Excel saved it. "CSV UTF-8" decodes directly; the older "CSV (delimitado por comas)" is
 * Windows-1252, which is what is left when the bytes are not valid UTF-8.
 */
export function decodeSheet(bytes: ArrayBuffer): string {
  try {
    return new TextDecoder("utf-8", { fatal: true }).decode(bytes);
  } catch {
    return new TextDecoder("windows-1252").decode(bytes);
  }
}
