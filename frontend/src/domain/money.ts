/** Money is always handled in integer cents, so amounts never accumulate rounding errors. */
export function formatMoney(cents: number): string {
  const sign = cents < 0 ? "-" : "";
  const absolute = Math.abs(cents);
  const soles = Math.floor(absolute / 100)
    .toString()
    .replace(/\B(?=(\d{3})+(?!\d))/g, ",");
  const fraction = (absolute % 100).toString().padStart(2, "0");
  return `${sign}S/ ${soles}.${fraction}`;
}

/** Reads what a person types, such as "12", "12.5" or "12,50". */
export function parseMoney(text: string): number | null {
  const clean = text.trim().replace(",", ".");
  if (!/^\d{1,9}(\.\d{0,2})?$/.test(clean)) return null;
  const [soles, fraction = ""] = clean.split(".");
  return Number(soles) * 100 + Number(fraction.padEnd(2, "0"));
}
