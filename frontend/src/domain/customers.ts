import { formatMoney } from "./money";

const dayOf = new Intl.DateTimeFormat("es-PE", { day: "numeric", month: "long", timeZone: "America/Lima" });

/** Whole days since a debt started, counted in Lima. */
export function daysOwed(owedSince: string | null | undefined, now: Date = new Date()): number | null {
  if (!owedSince) return null;
  const start = new Date(owedSince);
  const toDay = (date: Date) => Date.parse(date.toLocaleDateString("en-CA", { timeZone: "America/Lima" }));
  return Math.max(0, Math.round((toDay(now) - toDay(start)) / 86_400_000));
}

export function owedLabel(days: number | null): string | null {
  if (days === null) return null;
  if (days === 0) return "Debe desde hoy";
  if (days === 1) return "Debe desde ayer";
  return `Debe desde hace ${days} días`;
}

/** A polite reminder, written by the business, that the person sends from their own WhatsApp. */
export function reminderText(customerName: string, balanceCents: number, owedSince: string | null | undefined, tradeName: string): string {
  const since = owedSince ? ` desde el ${dayOf.format(new Date(owedSince))}` : "";
  return [
    `Hola, ${customerName}. Le saludamos de ${tradeName}.`,
    `Le recordamos que tiene un saldo pendiente de ${formatMoney(balanceCents)}${since}.`,
    "Puede pagar en la tienda o por Yape o Plin. ¡Gracias por su preferencia!",
  ].join("\n");
}

/** Opens WhatsApp with the message ready. Peruvian mobiles take the country code 51. */
export function whatsappLink(phone: string, text: string): string {
  return `https://wa.me/51${phone}?text=${encodeURIComponent(text)}`;
}

/** Never more than what is owed, and never zero. */
export function paymentProblem(amountCents: number | null, balanceCents: number): string | null {
  if (amountCents === null || amountCents <= 0) return "Escribe cuánto paga.";
  if (amountCents > balanceCents) return `No puede pagar más de lo que debe (${formatMoney(balanceCents)}).`;
  return null;
}
