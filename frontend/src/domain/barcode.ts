/**
 * Barcodes drawn by the system for shelf and garment labels: EAN-13 for numeric retail codes (our in-store "20…"
 * codes and factory ones), Code 128 for anything else a business typed. The result is a row of modules, "1" for a bar
 * and "0" for a space, that any renderer can draw.
 */

const EAN_L = ["0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011"];
const EAN_G = ["0100111", "0110011", "0011011", "0100001", "0011101", "0111001", "0000101", "0010001", "0001001", "0010111"];
const EAN_R = ["1110010", "1100110", "1101100", "1000010", "1011100", "1001110", "1010000", "1000100", "1001000", "1110100"];
/** Which of the left digits use the G set, decided by the first digit. */
const EAN_PARITY = ["LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL"];

/** The GS1 check digit of the digits before it. */
export function gs1CheckDigit(digits: string): number {
  let sum = 0;
  for (let index = 0; index < digits.length; index++) {
    const digit = Number(digits[digits.length - 1 - index]);
    sum += index % 2 === 0 ? digit * 3 : digit;
  }
  return (10 - (sum % 10)) % 10;
}

/** A valid EAN-13 (or a UPC-A, which is an EAN-13 with a leading zero), normalized to 13 digits. */
export function asEan13(code: string): string | null {
  const digits = /^\d{12}$/.test(code) ? `0${code}` : code;
  if (!/^\d{13}$/.test(digits)) return null;
  return gs1CheckDigit(digits.slice(0, 12)) === Number(digits[12]) ? digits : null;
}

export function ean13Modules(code: string): string {
  const parity = EAN_PARITY[Number(code[0])];
  let left = "";
  for (let index = 1; index <= 6; index++) left += (parity[index - 1] === "L" ? EAN_L : EAN_G)[Number(code[index])];
  let right = "";
  for (let index = 7; index <= 12; index++) right += EAN_R[Number(code[index])];
  return `101${left}01010${right}101`;
}

/** Code 128 bar and space widths, values 0 to 106 (106 is the stop, with its final bar). */
export const CODE128 = [
  "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213",
  "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132",
  "221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211",
  "212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
  "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331",
  "231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111",
  "314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
  "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
  "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
  "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141",
  "114131", "311141", "411131", "211412", "211214", "211232", "2331112",
];
const START_B = 104;
const STOP = 106;

function widthsToModules(widths: string): string {
  let modules = "";
  for (let index = 0; index < widths.length; index++) modules += (index % 2 === 0 ? "1" : "0").repeat(Number(widths[index]));
  return modules;
}

/** Code 128 set B: printable ASCII, enough for codes like "POLO-M-BL". Null for anything it cannot carry. */
export function code128Modules(text: string): string | null {
  if (text.length === 0 || !/^[\x20-\x7e]+$/.test(text)) return null;
  const values = [...text].map((char) => char.charCodeAt(0) - 32);
  const check = values.reduce((sum, value, index) => sum + value * (index + 1), START_B) % 103;
  return [START_B, ...values, check, STOP].map((value) => widthsToModules(CODE128[value])).join("");
}

/** The modules for a code, choosing the symbology a scanner expects for it. */
export function barcodeModules(code: string): { kind: "EAN13" | "CODE128"; modules: string; text: string } | null {
  const ean = asEan13(code);
  if (ean) return { kind: "EAN13", modules: ean13Modules(ean), text: ean };
  const modules = code128Modules(code);
  return modules ? { kind: "CODE128", modules, text: code } : null;
}
