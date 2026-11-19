import type { UnregisteredItem } from "@/lib/api";

/** Every sale of the same misc item, so the owner registers it once. */
export interface UnregisteredGroup {
  key: string;
  name: string;
  lineIds: string[];
  /** Thousandths, like every quantity. */
  quantity: number;
  lastPriceCents: number;
  lastSoldAt: string;
  sellers: string[];
}

const keyOf = (name: string) => name.trim().replace(/\s+/g, " ").toLocaleLowerCase("es-PE");

/** Groups by name, ignoring spaces and capitals, most recent sale first. */
export function groupUnregistered(items: UnregisteredItem[]): UnregisteredGroup[] {
  const groups = new Map<string, UnregisteredGroup>();
  const newestFirst = [...items].sort((first, second) => second.soldAt.localeCompare(first.soldAt));
  for (const item of newestFirst) {
    const key = keyOf(item.name);
    const group = groups.get(key);
    if (!group) {
      groups.set(key, {
        key,
        name: item.name.trim().replace(/\s+/g, " "),
        lineIds: [item.lineId],
        quantity: item.quantity,
        lastPriceCents: item.unitPriceCents,
        lastSoldAt: item.soldAt,
        sellers: item.soldByName ? [item.soldByName] : [],
      });
      continue;
    }
    group.lineIds.push(item.lineId);
    group.quantity += item.quantity;
    if (item.soldByName && !group.sellers.includes(item.soldByName)) group.sellers.push(item.soldByName);
  }
  return [...groups.values()];
}
