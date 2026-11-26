/** How a figure moved against the period before, in words the owner reads at a glance. */
export function changeText(current: number, previous: number, periodName: string): { text: string; tone: "up" | "down" | "same" } {
  if (previous === 0 && current === 0) return { text: `Igual que ${periodName}`, tone: "same" };
  // Nothing to compare with is not a rise: it is said plainly, without a green arrow.
  if (previous === 0) return { text: `Sin datos de ${periodName} para comparar`, tone: "same" };
  const change = Math.round(((current - previous) * 100) / Math.abs(previous));
  if (change === 0) return { text: `Igual que ${periodName}`, tone: "same" };
  return change > 0 ? { text: `${change} % más que ${periodName}`, tone: "up" } : { text: `${-change} % menos que ${periodName}`, tone: "down" };
}

/** The name of the period before, to compare: "ayer", "la semana pasada"… */
export function previousName(period: "DAY" | "WEEK" | "FORTNIGHT" | "MONTH"): string {
  return { DAY: "ayer", WEEK: "la semana pasada", FORTNIGHT: "la quincena pasada", MONTH: "el mes pasado" }[period];
}

/** Each bar's share of the largest one, from 0 to 100, so the biggest always fills the row. */
export function barShares(values: number[]): number[] {
  const top = Math.max(0, ...values);
  return values.map((value) => (top === 0 ? 0 : Math.max(value > 0 ? 2 : 0, Math.round((value * 100) / top))));
}

/** The busiest hours, so the owner knows when to have more hands at the counter. */
export function busiestHours(hours: { hour: number; totalCents: number }[], count = 3): number[] {
  return hours
    .filter((item) => item.totalCents > 0)
    .sort((a, b) => b.totalCents - a.totalCents || a.hour - b.hour)
    .slice(0, count)
    .map((item) => item.hour)
    .sort((a, b) => a - b);
}

export function hourLabel(hour: number): string {
  const suffix = hour < 12 ? "a. m." : "p. m.";
  const twelve = hour % 12 === 0 ? 12 : hour % 12;
  return `${twelve} ${suffix}`;
}

/** The hours worth drawing: from the first to the last one with sales, never fewer than eight. */
export function hourWindow(hours: { hour: number; totalCents: number }[]): { hour: number; totalCents: number }[] {
  const sold = hours.filter((item) => item.totalCents > 0).map((item) => item.hour);
  if (sold.length === 0) return hours.filter((item) => item.hour >= 8 && item.hour < 20);
  let first = Math.min(...sold);
  let last = Math.max(...sold);
  while (last - first < 7) {
    if (first > 0) first -= 1;
    if (last - first < 7 && last < 23) last += 1;
  }
  return hours.filter((item) => item.hour >= first && item.hour <= last);
}

const LOSS_REASONS: Record<string, string> = {
  LOSS: "Pérdida o robo",
  EXPIRED: "Vencido",
  INTERNAL_USE: "Uso del negocio",
  COUNT_LOSS: "Faltó al contar",
  ADJUSTMENT_OUT: "Ajuste",
  TRANSFER_LOSS: "No llegó en un traspaso",
};

/** How a person names why merchandise left without a sale. */
export function lossReasonLabel(reason: string): string {
  return LOSS_REASONS[reason] ?? reason;
}

/** One honest line comparing what was lost with the period before. */
export function lossComparison(valueCents: number, previousCents: number, periodName: string, money: (cents: number) => string): string {
  if (previousCents === 0) return valueCents === 0 ? `Tampoco hubo pérdidas ${periodName}.` : `Sin pérdidas registradas ${periodName} para comparar.`;
  if (valueCents === previousCents) return `Igual que ${periodName}.`;
  return valueCents < previousCents ? `${money(previousCents - valueCents)} menos que ${periodName}.` : `${money(valueCents - previousCents)} más que ${periodName}.`;
}
