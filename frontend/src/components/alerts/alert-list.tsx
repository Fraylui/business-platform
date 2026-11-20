import { ArrowRight, CircleCheck } from "lucide-react";
import Link from "next/link";
import type { AlertView } from "@/lib/api";

/**
 * What needs attention, each row leading to where it is solved. Nothing pending is good news, said plainly in the paid
 * green. The same list serves the owner's home and the alerts screen.
 */
export function AlertList({ alerts }: { alerts: AlertView[] }) {
  if (alerts.length === 0) {
    return (
      <p className="flex items-center gap-2.5 rounded-xl bg-stamp-wash px-4 py-3.5 text-sm font-medium text-stamp">
        <CircleCheck className="size-4.5 shrink-0" aria-hidden />
        Todo en orden por ahora.
      </p>
    );
  }
  return (
    <ul className="divide-y divide-rule-soft overflow-hidden rounded-xl border border-rule bg-shelf-raised">
      {alerts.map((alert) => (
        <li key={alert.kind}>
          <Link href={alert.link} className="group flex items-center gap-3 px-4 py-3 transition-colors hover:bg-shelf">
            <span className="grid h-7 min-w-7 place-items-center rounded-full bg-warn-wash px-1.5 font-mono text-xs font-semibold text-warn tabular">{alert.count}</span>
            <span className="min-w-0 flex-1">
              <span className="block truncate text-sm font-medium">{alert.title}</span>
              {alert.detail && <span className="block truncate text-[13px] text-ink-soft">{alert.detail}</span>}
            </span>
            <ArrowRight className="size-4 shrink-0 text-ink-faint transition-transform group-hover:translate-x-0.5 group-hover:text-ink" aria-hidden />
          </Link>
        </li>
      ))}
    </ul>
  );
}
