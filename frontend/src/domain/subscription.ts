/** Words for what a business pays: the notice its owner sees and the labels of the internal panel. */
import { formatDate } from "./inventory";
import { formatMoney } from "./money";

export type Status =
  "TRIAL" | "ACTIVE" | "DUE_SOON" | "GRACE" | "OVERDUE" | "SUSPENDED";

export const STATUS_LABELS: Record<Status, string> = {
  TRIAL: "Prueba",
  ACTIVE: "Al día",
  DUE_SOON: "Por vencer",
  GRACE: "En gracia",
  OVERDUE: "Vencido",
  SUSPENDED: "Suspendido",
};

export type Tone = "calm" | "warn" | "danger";

export const STATUS_TONES: Record<Status, Tone> = {
  TRIAL: "calm",
  ACTIVE: "calm",
  DUE_SOON: "warn",
  GRACE: "warn",
  OVERDUE: "danger",
  SUSPENDED: "danger",
};

export const METHOD_LABELS: Record<string, string> = {
  YAPE: "Yape",
  PLIN: "Plin",
  TRANSFER: "Transferencia",
  CASH: "Efectivo",
};

/** Days of trial left before the owner starts hearing about it. */
const TRIAL_WARNING_DAYS = 5;

/** What the owner is told at the top of every screen, or null when there is nothing to say. */
export function noticeText(notice: {
  status: Status;
  coveredUntil: string;
  daysLeft: number;
  priceCents: number;
}): { text: string; tone: Tone } | null {
  const day = formatDate(notice.coveredUntil);
  const price = formatMoney(notice.priceCents);
  switch (notice.status) {
    case "ACTIVE":
      return null;
    case "TRIAL":
      if (notice.daysLeft > TRIAL_WARNING_DAYS) return null;
      return {
        text:
          notice.daysLeft === 0
            ? "Tu prueba gratis termina hoy."
            : `Tu prueba gratis termina el ${day}.`,
        tone: "calm",
      };
    case "DUE_SOON":
      return {
        text:
          notice.daysLeft === 0
            ? `Tu suscripción de ${price} vence hoy.`
            : `Tu suscripción de ${price} vence el ${day}.`,
        tone: "warn",
      };
    case "GRACE":
      return {
        text: `Tu suscripción venció el ${day}. Paga pronto para seguir sin interrupciones.`,
        tone: "warn",
      };
    case "OVERDUE":
      return {
        text: `Tu suscripción venció el ${day}. Tu negocio podría ser suspendido.`,
        tone: "danger",
      };
    case "SUSPENDED":
      return {
        text: "Tu negocio está suspendido por falta de pago. Tus datos están guardados y vuelves a trabajar apenas registremos tu pago.",
        tone: "danger",
      };
  }
}
