import type { ReactNode } from "react";
import { platformName } from "@/lib/platform";

interface AuthShellProps {
  sign: string;
  lead: string;
  ticketLabel: string;
  /** Where a multi-step form is, shown as a row of segments above the ticket. */
  progress?: { step: number; total: number };
  children: ReactNode;
  footer: ReactNode;
}

/** The platform's mark, then the shop sign on one side and a paper ticket holding the form on the other. */
export function AuthShell({ sign, lead, ticketLabel, progress, children, footer }: AuthShellProps) {
  return (
    <div className="mx-auto flex min-h-dvh w-full max-w-6xl flex-col px-4 sm:px-8">
      <header className="flex h-16 items-center gap-2.5">
        {/* eslint-disable-next-line @next/next/no-img-element -- a 24 px static mark needs no image pipeline */}
        <img src="/icon.svg" alt="" width={24} height={24} className="size-6" />
        {platformName && <span className="font-display text-[15px] font-semibold tracking-tight">{platformName}</span>}
      </header>
      <main className="grid flex-1 content-start gap-x-16 gap-y-8 pt-6 pb-10 lg:grid-cols-[minmax(0,1fr)_28rem] lg:content-center lg:items-center lg:pt-0 lg:pb-16">
        <div>
          <h1 className="font-display text-[2.25rem] leading-tight font-semibold tracking-tight sm:text-5xl">{sign}</h1>
          <p className="mt-3 max-w-md text-[17px] text-ink-mid sm:text-lg">{lead}</p>
        </div>

        <div>
          {progress && (
            <ol aria-label={`Paso ${progress.step + 1} de ${progress.total}`} className="mb-3 grid gap-1.5" style={{ gridTemplateColumns: `repeat(${progress.total}, minmax(0, 1fr))` }}>
              {Array.from({ length: progress.total }, (_, index) => (
                <li key={index} aria-hidden className={`h-1 rounded-full transition-colors duration-200 ${index <= progress.step ? "bg-sign" : "bg-rule"}`} />
              ))}
            </ol>
          )}
          <div className="paper-shadow">
            <div className="torn-paper px-5 pt-7 pb-8">
              <p className="font-mono text-xs text-paper-ink-soft">{ticketLabel}</p>
              <div className="dashed-rule mt-3 mb-4" />
              {children}
            </div>
          </div>
          <div className="mt-4 text-center">{footer}</div>
        </div>
      </main>
    </div>
  );
}
