"use client";

import type { TransferPrintModel } from "@/domain/transfers";

const dateTime = new Intl.DateTimeFormat("es-PE", { dateStyle: "medium", timeStyle: "short", timeZone: "America/Lima" });

/** The internal transfer document on paper: what travels, from where to where, and the notice that it is not a guide. */
export function TransferPaper({ model, sentAt, status, printable }: { model: TransferPrintModel; sentAt: string; status: string | null; printable?: boolean }) {
  return (
    <div id={printable ? "printable-transfer" : undefined} className="torn-paper px-4 pt-6 pb-7 font-mono text-[0.8125rem]">
      <p className="text-center font-sans text-base font-semibold">{model.tradeName}</p>
      <p className="mt-1 text-center text-sm font-semibold">{model.title.toUpperCase()}</p>
      {status && <p className="mt-0.5 text-center font-sans text-xs text-paper-ink-soft">{status}</p>}
      <div className="dashed-rule my-2.5" />
      <p>{model.route}</p>
      <p className="text-paper-ink-soft">{dateTime.format(new Date(sentAt))}</p>
      {model.sentBy && <p className="text-paper-ink-soft">Envió: {model.sentBy}</p>}
      {model.note && <p className="text-paper-ink-soft">Nota: {model.note}</p>}
      <div className="dashed-rule my-2.5" />
      <ul className="space-y-1.5">
        {model.lines.map((line, index) => (
          <li key={index}>
            <div className="flex justify-between gap-3">
              <span>{line.description}</span>
              <span className="whitespace-nowrap tabular">
                {line.received !== null && line.received !== line.sent ? `${line.received} de ${line.sent}` : line.sent}
              </span>
            </div>
            {line.detail && <p className="text-xs text-paper-ink-soft">{line.detail}</p>}
          </li>
        ))}
      </ul>
      <div className="dashed-rule my-2.5" />
      <p className="text-center font-sans text-sm font-semibold">{model.notice}</p>
    </div>
  );
}
