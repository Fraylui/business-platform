export type AlertKind = "LOW_STOCK" | "EXPIRING" | "OVERDUE_CREDIT" | "WALLET_PENDING" | "SUPPLIER_DUE" | "LAYAWAY_OVERDUE" | "WORK_ORDER_LATE" | "NRUS_LIMIT";

/** Every alert the system knows, in the order the owner thinks about them: goods, money owed to us, money we owe, promises. */
export const ALERT_KINDS: { kind: AlertKind; label: string; detail: string }[] = [
  { kind: "LOW_STOCK", label: "Poco stock", detail: "Un producto llegó a su mínimo." },
  { kind: "EXPIRING", label: "Por vencer", detail: "Un lote vence pronto." },
  { kind: "WALLET_PENDING", label: "Pagos por confirmar", detail: "Hay Yape o Plin del día sin confirmar." },
  { kind: "OVERDUE_CREDIT", label: "Fiado atrasado", detail: "Un cliente debe desde hace tiempo." },
  { kind: "SUPPLIER_DUE", label: "Deudas con proveedores", detail: "Una compra vence pronto." },
  { kind: "LAYAWAY_OVERDUE", label: "Separados vencidos", detail: "Pasó la fecha y nadie lo recogió." },
  { kind: "WORK_ORDER_LATE", label: "Órdenes atrasadas", detail: "Pasó la fecha de entrega prometida." },
  { kind: "NRUS_LIMIT", label: "Límite del Nuevo RUS", detail: "Las ventas o compras del mes se acercan al tope." },
];

/** The server's public key arrives in base64url; the browser wants the raw bytes. */
export function keyBytes(base64url: string): Uint8Array<ArrayBuffer> {
  const padded = base64url.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (base64url.length % 4)) % 4);
  const raw = atob(padded);
  const bytes = new Uint8Array(new ArrayBuffer(raw.length));
  for (let index = 0; index < raw.length; index += 1) bytes[index] = raw.charCodeAt(index);
  return bytes;
}

/** "21:00" for the hour the daily summary arrives. */
export function hourText(hour: number): string {
  return `${String(hour).padStart(2, "0")}:00`;
}
