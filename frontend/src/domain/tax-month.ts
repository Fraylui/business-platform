/** Words for "Your month with SUNAT": the due date, the month's name and what each regime pays. */

const monthName = new Intl.DateTimeFormat("es-PE", { month: "long", year: "numeric", timeZone: "UTC" });
const dueDay = new Intl.DateTimeFormat("es-PE", { weekday: "long", day: "numeric", month: "long", timeZone: "UTC" });

/** "2026-10" → "octubre de 2026". */
export function periodName(period: string): string {
  const [year, month] = period.split("-").map(Number);
  return monthName.format(new Date(Date.UTC(year, month - 1, 1)));
}

/** The month before or after, as "YYYY-MM". */
export function shiftPeriod(period: string, months: number): string {
  const [year, month] = period.split("-").map(Number);
  const moved = new Date(Date.UTC(year, month - 1 + months, 1));
  return `${moved.getUTCFullYear()}-${String(moved.getUTCMonth() + 1).padStart(2, "0")}`;
}

export type DueTone = "calm" | "soon" | "late" | "unknown";

/** How the due date reads, and how loud: three days or less is soon. */
export function dueText(period: string, dueDate: string | null | undefined, daysLeft: number | null | undefined): { text: string; tone: DueTone } {
  const month = periodName(period).replace(/ de \d{4}$/, "");
  if (!dueDate || daysLeft == null) {
    return { text: `SUNAT aún no publica la fecha para declarar ${month}.`, tone: "unknown" };
  }
  const [year, m, day] = dueDate.split("-").map(Number);
  const when = dueDay.format(new Date(Date.UTC(year, m - 1, day)));
  if (daysLeft < 0) return { text: `La declaración de ${month} venció el ${when}.`, tone: "late" };
  if (daysLeft === 0) return { text: `La declaración de ${month} vence hoy.`, tone: "soon" };
  const left = daysLeft === 1 ? "mañana" : `en ${daysLeft} días`;
  return { text: `La declaración de ${month} vence el ${when} (${left}).`, tone: daysLeft <= 3 ? "soon" : "calm" };
}

export const REGIME_NAMES: Record<string, string> = {
  NRUS: "Nuevo RUS",
  RER: "Régimen Especial (RER)",
  RMT: "Régimen MYPE Tributario",
  GENERAL: "Régimen General",
};

/** "1 %" or "1.5 %". */
export function rateText(basisPoints: number): string {
  return `${(basisPoints / 100).toLocaleString("es-PE", { maximumFractionDigits: 2 })} %`;
}
