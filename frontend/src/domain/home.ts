import type { MyAccess } from "@/lib/api";

/** The owner and whoever reads the numbers start on the day's overview; whoever only sells starts at the counter. */
export function seesOverview(access: Pick<MyAccess, "owner" | "permissions">): boolean {
  return access.owner || "REPORT_VIEW" in access.permissions;
}

/** A greeting that fits the hour in Peru, the way someone at the shop would say it. */
export function greeting(hour: number): string {
  if (hour < 12) return "Buenos días";
  if (hour < 19) return "Buenas tardes";
  return "Buenas noches";
}

/** The hour of the day in Peru, whatever the device's own time zone. */
export function hourInPeru(now: Date): number {
  return Number(new Intl.DateTimeFormat("en-US", { hour: "numeric", hourCycle: "h23", timeZone: "America/Lima" }).format(now));
}

/** The hours sold so far, added up, so the line rises through the day instead of jumping. */
export function runningTotals(hours: { hour: number; totalCents: number }[], upTo: number): number[] {
  let total = 0;
  return hours
    .filter((item) => item.hour <= upTo)
    .sort((a, b) => a.hour - b.hour)
    .map((item) => (total += item.totalCents));
}
