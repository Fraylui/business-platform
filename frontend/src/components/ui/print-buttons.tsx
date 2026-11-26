"use client";

import { Printer } from "lucide-react";

/**
 * Prints the element with {@code targetId} on a ticket (80 mm, the page size of the stylesheet) or on an A4 sheet, which
 * can also be saved as PDF. The A4 page size lives only while printing.
 */
export function PrintButtons({ targetId }: { targetId: string }) {
  const print = (format: "ticket" | "a4") => {
    let page: HTMLStyleElement | null = null;
    if (format === "a4") {
      page = document.createElement("style");
      page.textContent = `@media print { @page { size: A4; margin: 14mm; } #${targetId} { width: 100% !important; font-size: 11pt; } }`;
      document.head.appendChild(page);
    }
    const cleanUp = () => {
      page?.remove();
      window.removeEventListener("afterprint", cleanUp);
    };
    window.addEventListener("afterprint", cleanUp);
    window.print();
  };
  return (
    <div className="flex overflow-hidden rounded-xl border border-rule-strong">
      <button type="button" onClick={() => print("ticket")} className="flex h-12 flex-1 items-center justify-center gap-2 font-semibold hover:bg-shelf">
        <Printer className="size-4" aria-hidden />
        Ticket
      </button>
      <button type="button" onClick={() => print("a4")} className="h-12 border-l border-rule-strong px-3 font-semibold hover:bg-shelf">
        A4
      </button>
    </div>
  );
}
