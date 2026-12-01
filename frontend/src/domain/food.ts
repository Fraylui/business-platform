import type { DiningTable, OrderLine } from "@/lib/api";

export type TableStatus = DiningTable["status"];

const TABLE_STATUS: Record<TableStatus, string> = {
  FREE: "Libre",
  OPEN: "Ocupada",
  TO_CHARGE: "Por cobrar",
};

export function tableStatusLabel(status: TableStatus): string {
  return TABLE_STATUS[status];
}

/** Whole minutes since a moment, never negative when the phone's clock runs a little behind. */
export function minutesSince(since: string, now: number): number {
  return Math.max(0, Math.floor((now - Date.parse(since)) / 60_000));
}

export function elapsedLabel(minutes: number): string {
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  return rest === 0 ? `${hours} h` : `${hours} h ${rest} min`;
}

/** A round the kitchen has had this long is late: the screen marks it so it is cooked first. */
export const LATE_MINUTES = 15;

export interface ServedLine {
  line: OrderLine;
  /** The options chosen for a menu, shown under it. */
  choices: OrderLine[];
}

/** The order's dishes with each menu's options under it, in the order they were asked for. */
export function servedLines(lines: OrderLine[]): ServedLine[] {
  const choices = new Map<string, OrderLine[]>();
  for (const line of lines) {
    if (line.parentLineId) choices.set(line.parentLineId, [...(choices.get(line.parentLineId) ?? []), line]);
  }
  return lines.filter((line) => !line.parentLineId).map((line) => ({ line, choices: choices.get(line.id) ?? [] }));
}

/** What the chosen dishes cost. Only open dishes count: what was charged or voided is not charged again. */
export function selectionTotal(lines: OrderLine[], selected: ReadonlySet<string>): number {
  return lines.filter((line) => line.status === "OPEN" && !line.parentLineId && selected.has(line.id)).reduce((sum, line) => sum + line.totalCents, 0);
}

/** The dishes that can still be charged. */
export function chargeableIds(lines: OrderLine[]): string[] {
  return lines.filter((line) => line.status === "OPEN" && !line.parentLineId).map((line) => line.id);
}

/** One dish the waiter is about to send, before it goes to the kitchen. */
export interface DraftDish {
  key: string;
  productId: string;
  name: string;
  priceCents: number;
  quantity: number;
  note: string;
  choices: string[];
  choiceNames: string[];
}

/** Adding the same plain dish again raises its quantity; a dish with a note or choices stays on its own line. */
export function addDish(draft: DraftDish[], dish: Omit<DraftDish, "key" | "quantity"> & { quantity?: number }): DraftDish[] {
  const quantity = dish.quantity ?? 1000;
  const plain = dish.note.trim() === "" && dish.choices.length === 0;
  const same = plain ? draft.find((item) => item.productId === dish.productId && item.note.trim() === "" && item.choices.length === 0) : undefined;
  if (same) return draft.map((item) => (item === same ? { ...item, quantity: item.quantity + quantity } : item));
  return [...draft, { ...dish, quantity, key: `${dish.productId}-${draft.length}-${dish.choices.join(".")}` }];
}

export function draftTotal(draft: DraftDish[]): number {
  return draft.reduce((sum, item) => sum + Math.round((item.priceCents * item.quantity) / 1000), 0);
}
