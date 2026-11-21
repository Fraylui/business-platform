import { formatStock, type StockUnit } from "./inventory";

export interface OrderLine {
  name: string;
  unit: string;
  suggested: number;
  presentationName?: string | null;
  presentationFactor: number;
  presentations: number;
}

/** How much to ask for, in the words a supplier uses: packs when it is bought by the pack, units otherwise. */
export function orderAmount(line: OrderLine): string {
  if (line.presentationName && line.presentationFactor !== 1000) return `${line.presentations} × ${line.presentationName}`;
  return formatStock(line.presentations * line.presentationFactor, line.unit as StockUnit);
}

/** A short, polite order ready to send to the supplier. */
export function orderMessage(supplierName: string | null | undefined, tradeName: string, lines: OrderLine[]): string {
  const greeting = supplierName ? `Hola, ${supplierName}.` : "Hola.";
  const items = lines.map((line) => `• ${orderAmount(line)} de ${line.name}`).join("\n");
  return `${greeting} Para ${tradeName} quisiera pedir:\n${items}\nGracias.`;
}

/** How long what is left will last, in words. */
export function lastsFor(daysLeft: number | null | undefined): string {
  if (daysLeft == null) return "No se vendió en cuatro semanas";
  if (daysLeft === 0) return "Se acaba hoy";
  return daysLeft === 1 ? "Alcanza para 1 día" : `Alcanza para ${daysLeft} días`;
}
