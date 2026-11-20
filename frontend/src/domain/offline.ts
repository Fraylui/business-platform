import { ApiError, type SaleItem } from "../lib/api";

/** Sales kept on a device longer than this are shown in red: the phone could lose them. */
export const OVERDUE_HOURS = 72;

/** The connection or the server is down: the sale can be kept on the device and sent later. */
export function isUnreachable(failure: unknown): boolean {
  return failure instanceof ApiError && (failure.status === 0 || (failure.status >= 502 && failure.status <= 504));
}

/** The reference printed on a ticket made without internet: the device's code and its own count. */
export function offlineRef(deviceCode: string, sequence: number): string {
  return `SN-${deviceCode}-${String(sequence).padStart(4, "0")}`;
}

/** Eight letters or digits that tell this device's tickets apart from another's; a clash between two devices is negligible. */
export function newDeviceCode(random: () => number = Math.random): string {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  return Array.from({ length: 8 }, () => alphabet[Math.floor(random() * alphabet.length)]).join("");
}

function plain(text: string): string {
  return text.normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase().trim();
}

/**
 * Finds products in the catalog kept on the device, the way the server would: every word must appear, a barcode matches
 * exactly, and names that start with what was typed come first.
 */
export function searchSnapshot(items: SaleItem[], query: string, filters: { line?: string | null; brand?: string | null } = {}, limit = 30): SaleItem[] {
  const text = plain(query);
  const words = text.split(/\s+/).filter(Boolean);
  const code = query.trim();
  const matches = items.filter((item) => {
    if (filters.line && plain(item.lineName ?? "") !== plain(filters.line)) return false;
    if (filters.brand && plain(item.brand ?? "") !== plain(filters.brand)) return false;
    if (words.length === 0) return true;
    if (code && (item.presentations.some((option) => option.barcode === code) || item.variants.some((option) => option.barcode === code))) return true;
    const haystack = plain([item.name, item.brand, item.lineName, item.compatibility].filter(Boolean).join(" "));
    return words.every((word) => haystack.includes(word));
  });
  const first = (item: SaleItem) => (text && plain(item.name).startsWith(text) ? 0 : 1);
  return matches.sort((a, b) => first(a) - first(b) || plain(a.name).localeCompare(plain(b.name))).slice(0, limit);
}

export interface QueuedSummary {
  pending: number;
  failed: number;
  overdue: number;
}

/** How many sales wait on the device, how many the server turned down, and how many are too old to leave there. */
export function queueSummary(entries: { soldAt: string; failure: string | null }[], now: Date): QueuedSummary {
  const limit = now.getTime() - OVERDUE_HOURS * 3_600_000;
  return {
    pending: entries.filter((entry) => !entry.failure).length,
    failed: entries.filter((entry) => entry.failure).length,
    overdue: entries.filter((entry) => new Date(entry.soldAt).getTime() < limit).length,
  };
}
