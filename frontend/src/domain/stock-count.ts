import { hasAllWords } from "./text";

export interface CountItem {
  productId: string;
  variantId: string;
  name: string;
  unit: string;
}

export interface CountedItem extends CountItem {
  counted: number;
  difference?: number | null;
}

/** What is left to count that matches the search, in the order the shelf is walked: by name. */
export function itemsToCount(pending: CountItem[], query: string, limit = 40): CountItem[] {
  return pending.filter((item) => hasAllWords(item.name, query)).slice(0, limit);
}

/** How far the count has gone, in words. */
export function countProgress(counted: number, pending: number): string {
  if (counted === 0) return pending === 1 ? "Falta contar 1 producto" : `Faltan contar ${pending} productos`;
  if (pending === 0) return counted === 1 ? "Contaste 1 producto, no falta ninguno" : `Contaste ${counted} productos, no falta ninguno`;
  return `Contaste ${counted} · ${pending === 1 ? "falta 1" : `faltan ${pending}`}`;
}

/** The counted items with a difference first, the largest ones first; for the manager's review. */
export function forReview<T extends CountedItem>(lines: T[]): T[] {
  return [...lines].sort((a, b) => Math.abs(b.difference ?? 0) - Math.abs(a.difference ?? 0));
}
