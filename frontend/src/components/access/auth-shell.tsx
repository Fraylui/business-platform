import type { ReactNode } from "react";

interface AuthShellProps {
  sign: string;
  lead: string;
  ticketLabel: string;
  children: ReactNode;
  footer: ReactNode;
}

/** The hand-painted shop sign on one side and a paper ticket holding the form on the other. */
export function AuthShell({ sign, lead, ticketLabel, children, footer }: AuthShellProps) {
  return (
    <main className="mx-auto grid min-h-dvh w-full max-w-6xl items-center gap-x-16 gap-y-6 px-4 py-8 sm:px-8 lg:grid-cols-[minmax(0,1fr)_28rem]">
      <div>
        <h1 className="font-display text-6xl leading-none font-black tracking-tight uppercase sm:text-8xl">{sign}</h1>
        <p className="mt-3 max-w-md text-lg text-ink-mid">{lead}</p>
      </div>

      <div>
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
  );
}
