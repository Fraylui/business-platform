import { formatMoney } from "./money";

export type CommissionPeriod = "DAY" | "WEEK" | "FORTNIGHT" | "MONTH";

const MONTHS = ["ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "set", "oct", "nov", "dic"];

function parts(day: string): [number, number, number] {
  const [year, month, date] = day.split("-").map(Number);
  return [year, month, date];
}

function iso(year: number, month: number, date: number): string {
  return new Date(Date.UTC(year, month - 1, date)).toISOString().slice(0, 10);
}

function shortDay(day: string): string {
  const [, month, date] = parts(day);
  return `${date} ${MONTHS[month - 1]}`;
}

/** The current period that contains {@code today}: weeks start on Monday, fortnights split at the 15th. */
export function periodRange(period: CommissionPeriod, today: string): { from: string; to: string; label: string } {
  const [year, month, date] = parts(today);
  if (period === "DAY") return { from: today, to: today, label: "Hoy" };
  if (period === "WEEK") {
    const weekday = (new Date(Date.UTC(year, month - 1, date)).getUTCDay() + 6) % 7;
    const from = iso(year, month, date - weekday);
    return { from, to: iso(year, month, date - weekday + 6), label: `Semana del ${shortDay(from)}` };
  }
  const lastDay = new Date(Date.UTC(year, month, 0)).getUTCDate();
  if (period === "FORTNIGHT") {
    return date <= 15
      ? { from: iso(year, month, 1), to: iso(year, month, 15), label: `1 al 15 de ${MONTHS[month - 1]}` }
      : { from: iso(year, month, 16), to: iso(year, month, lastDay), label: `16 al ${lastDay} de ${MONTHS[month - 1]}` };
  }
  return { from: iso(year, month, 1), to: iso(year, month, lastDay), label: `Mes de ${MONTHS[month - 1]}` };
}

/** A day inside the period just before the one that starts on {@code from}. */
export function previousPeriod(from: string): string {
  const [year, month, date] = parts(from);
  return iso(year, month, date - 1);
}

/** How a rule reads in a sentence, in the business's words. */
export function ruleText(rule: { kind: string; percent?: number | null; amountCents?: number | null }, base: "CHARGED" | "LIST" = "CHARGED"): string {
  if (rule.kind === "PERCENT") return `${String(rule.percent).replace(".", ",")} % ${base === "LIST" ? "del precio normal" : "de lo cobrado"}`;
  if (rule.kind === "FIXED") return `${formatMoney(rule.amountCents ?? 0)} por unidad`;
  return "Sin comisión";
}

/** A typed percentage like "40" or "12,5", with at most two decimals, from above 0 up to 100. */
export function parsePercent(text: string): number | null {
  const clean = text.trim().replace(",", ".");
  if (!/^\d{1,3}(\.\d{1,2})?$/.test(clean)) return null;
  const value = Number(clean);
  return value > 0 && value <= 100 ? value : null;
}

/** The stretches of time a screen can show, in the order people think of them. */
export const PERIOD_OPTIONS: { value: CommissionPeriod; label: string }[] = [
  { value: "DAY", label: "Día" },
  { value: "WEEK", label: "Semana" },
  { value: "FORTNIGHT", label: "Quincena" },
  { value: "MONTH", label: "Mes" },
];
