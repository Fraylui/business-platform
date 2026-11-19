/** Quantities travel as thousandths of the base unit and money as cents, like in the server. */
export const ONE_UNIT = 1000;

export type StockUnit = "UNIT" | "KILOGRAM" | "LITER" | "METER";

export const unitLabels: Record<StockUnit, { short: string; name: string }> = {
  UNIT: { short: "und.", name: "Unidad" },
  KILOGRAM: { short: "kg", name: "Kilo" },
  LITER: { short: "L", name: "Litro" },
  METER: { short: "m", name: "Metro" },
};

const MONTHS = ["ene.", "feb.", "mar.", "abr.", "may.", "jun.", "jul.", "ago.", "set.", "oct.", "nov.", "dic."];

/** Reads what a person types, with comma or point, without floating point surprises. */
function parseScaled(text: string, decimals: number): number | null {
  const clean = text.trim().replace(",", ".");
  const match = new RegExp(`^(\\d{1,12})(?:\\.(\\d{0,${decimals}}))?$`).exec(clean);
  if (!match) return null;
  const whole = Number(match[1]) * 10 ** decimals;
  const fraction = Number((match[2] ?? "").padEnd(decimals, "0") || "0");
  return whole + fraction;
}

export const toThousandths = (text: string) => parseScaled(text, 3);
export const toCents = (text: string) => parseScaled(text, 2);

function trimmedDecimal(value: number, scale: number): string {
  const fixed = (value / scale).toFixed(String(scale).length - 1);
  return fixed.includes(".") ? fixed.replace(/\.?0+$/, "") : fixed;
}

export const thousandthsToText = (value: number) => trimmedDecimal(value, ONE_UNIT);
export const centsToText = (value: number) => (value / 100).toFixed(2);

export function formatStock(thousandths: number, unit: StockUnit): string {
  return `${trimmedDecimal(thousandths, ONE_UNIT).replace(".", ",")} ${unitLabels[unit].short}`;
}

export function formatDate(isoDate: string): string {
  const [year, month, day] = isoDate.split("-").map(Number);
  return `${day} ${MONTHS[month - 1]} ${year}`;
}

export function todayInPeru(): string {
  return new Date().toLocaleDateString("en-CA", { timeZone: "America/Lima" });
}

export function expiryState(expiresOn: string | null | undefined, today: string, alertDays: number): "none" | "expired" | "soon" | "ok" {
  if (!expiresOn) return "none";
  if (expiresOn < today) return "expired";
  const days = (Date.parse(`${expiresOn}T00:00:00Z`) - Date.parse(`${today}T00:00:00Z`)) / 86_400_000;
  return days <= alertDays ? "soon" : "ok";
}

/** Accepts one number per line, or separated by commas or spaces, as scanners deliver them. */
export function parseSerials(text: string): string[] {
  return [...new Set(text.split(/[\s,;]+/).map((serial) => serial.trim()).filter(Boolean))];
}

/** The cost of the whole entry, from what one unit costs. */
export function totalCost(unitCostCents: number, thousandths: number): number {
  return Math.round((unitCostCents * thousandths) / ONE_UNIT);
}

export const MAX_ALTERNATIVES = 5;

/** Adds a product to offer instead, never the product itself, never twice and never more than the server allows. */
export function withAlternative<T extends { id: string }>(chosen: T[], candidate: T, productId: string): T[] {
  if (candidate.id === productId || chosen.some((item) => item.id === candidate.id) || chosen.length >= MAX_ALTERNATIVES) return chosen;
  return [...chosen, candidate];
}
