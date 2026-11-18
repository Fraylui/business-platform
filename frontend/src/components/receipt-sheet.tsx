"use client";

import { MessageCircle, Printer } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import type { SampleBusiness } from "@/data/businesses";
import { customerFullName, formatMoney, type CompletedSale, type Customer, type PaymentMethod } from "@/domain/sale";
import { Sheet } from "./sheet";

interface ReceiptSheetProps {
  sale: CompletedSale | null;
  receiptNumber: number;
  business: SampleBusiness;
  customers: Customer[];
  onNext: () => void;
}

export const methodLabel: Record<PaymentMethod, string> = {
  cash: "Efectivo",
  yape: "Yape",
  plin: "Plin",
  credit: "Fiado",
};

const dateFormat = new Intl.DateTimeFormat("es-PE", { dateStyle: "short", timeStyle: "short", timeZone: "America/Lima" });

function whatsappMessage(sale: CompletedSale, number: string, business: SampleBusiness): string {
  const rows = sale.lines.map(
    (line) => `${line.quantity} x ${line.name}${line.detail ? ` (${line.detail})` : ""}: ${formatMoney(line.unitPriceCents * line.quantity)}`,
  );
  return [
    business.tradeName,
    `Ticket interno ${number}`,
    "",
    ...rows,
    "",
    `Total: ${formatMoney(sale.totalCents)}`,
    `Pago: ${methodLabel[sale.payment.method]}`,
    "",
    "Documento de control interno. No es comprobante de pago.",
  ].join("\n");
}

export function ReceiptSheet({ sale, receiptNumber, business, customers, onNext }: ReceiptSheetProps) {
  return (
    <Sheet open={sale !== null} title="Venta registrada" onClose={onNext}>
      {sale && (
        <ReceiptBody
          key={sale.id}
          sale={sale}
          receiptNumber={receiptNumber}
          business={business}
          customers={customers}
          onNext={onNext}
        />
      )}
    </Sheet>
  );
}

function ReceiptBody({ sale, receiptNumber, business, customers, onNext }: ReceiptSheetProps & { sale: CompletedSale }) {
  const [phone, setPhone] = useState("");
  const [sharing, setSharing] = useState(false);
  const nextRef = useRef<HTMLButtonElement>(null);
  const number = `T-${receiptNumber.toString().padStart(4, "0")}`;
  const isCredit = sale.payment.method === "credit";
  const debtor =
    sale.payment.method === "credit"
      ? customers.find((customer) => customer.id === (sale.payment as { customerId: string }).customerId)
      : undefined;
  const validPhone = /^9\d{8}$/.test(phone);
  const link = `https://wa.me/51${phone}?text=${encodeURIComponent(whatsappMessage(sale, number, business))}`;

  useEffect(() => {
    nextRef.current?.focus({ preventScroll: true });
  }, []);

  return (
    <div className="px-5 pt-4">
      {sale.changeCents > 0 && (
        <div className="mb-4 flex items-baseline justify-between gap-3 rounded-xl bg-stamp-wash px-4 py-3 text-stamp">
          <span className="text-lg font-bold whitespace-nowrap">Dar de vuelto</span>
          <span className="font-display text-5xl leading-none font-black whitespace-nowrap tabular">{formatMoney(sale.changeCents)}</span>
        </div>
      )}

      <div className="paper-shadow">
        <div id="printable-receipt" className="torn-paper printing px-4 pt-6 pb-7 font-mono text-[0.8125rem]">
          <p className="text-center font-sans text-base font-bold">{business.tradeName}</p>
          <p className="text-center text-paper-ink-soft">
            {business.district} · {business.phone}
          </p>
          <div className="dashed-rule my-2.5" />
          <div className="flex justify-between text-paper-ink-soft">
            <span>{number}</span>
            <span>{dateFormat.format(new Date(sale.soldAt))}</span>
          </div>
          <div className="dashed-rule my-2.5" />

          <ul className="space-y-1.5">
            {sale.lines.map((line) => (
              <li key={line.lineId}>
                <div className="flex justify-between gap-3">
                  <span>
                    {line.quantity} x {line.name}
                  </span>
                  <span className="tabular">{formatMoney(line.unitPriceCents * line.quantity)}</span>
                </div>
                {line.detail && <p className="text-xs text-paper-ink-soft">{line.detail}</p>}
              </li>
            ))}
          </ul>

          <div className="dashed-rule my-2.5" />
          <div className="flex items-end justify-between">
            <span className="font-semibold">TOTAL</span>
            <span className="font-display text-4xl leading-none font-black tabular">{formatMoney(sale.totalCents)}</span>
          </div>
          <div className="mt-2 flex items-center justify-between gap-3">
            <div className="min-w-0 text-paper-ink-soft">
              <p>Pago: {methodLabel[sale.payment.method]}</p>
              {debtor && <p>Cliente: {customerFullName(debtor)}</p>}
            </div>
            <span
              aria-hidden
              className={`stamped shrink-0 rounded-md border-[3px] px-2.5 py-0.5 font-display text-3xl leading-tight font-black tracking-wider uppercase ${
                isCredit ? "border-paper-notebook text-paper-notebook" : "border-paper-stamp text-paper-stamp"
              }`}
            >
              {isCredit ? "Fiado" : "Pagado"}
            </span>
          </div>

          <div className="dashed-rule my-2.5" />
          <p className="text-center text-xs font-semibold">CONTROL INTERNO</p>
          <p className="text-center text-xs text-paper-ink-soft">No es comprobante de pago</p>

        </div>
      </div>

      <div className="mt-5 grid grid-cols-2 gap-2">
        <button
          type="button"
          aria-expanded={sharing}
          onClick={() => setSharing(!sharing)}
          className="flex h-13 items-center justify-center gap-2 rounded-xl border border-rule font-semibold transition-colors hover:border-rule-strong"
        >
          <MessageCircle className="size-4.5" aria-hidden />
          WhatsApp
        </button>
        <button
          type="button"
          onClick={() => window.print()}
          className="flex h-13 items-center justify-center gap-2 rounded-xl border border-rule font-semibold transition-colors hover:border-rule-strong"
        >
          <Printer className="size-4.5" aria-hidden />
          Imprimir
        </button>
      </div>

      {sharing && (
        <div className="mt-3">
          <label htmlFor="whatsapp-phone" className="text-sm font-semibold text-ink-mid">
            Celular del cliente
          </label>
          <div className="mt-1 flex gap-2">
            <input
              id="whatsapp-phone"
              value={phone}
              onChange={(event) => setPhone(event.target.value.replace(/\D/g, "").slice(0, 9))}
              inputMode="numeric"
              autoComplete="off"
              placeholder="9 dígitos"
              className="h-13 min-w-0 flex-1 rounded-xl border border-rule bg-well px-4 font-mono text-lg outline-none placeholder:font-sans placeholder:text-ink-soft focus:border-notebook"
            />
            <a
              href={validPhone ? link : undefined}
              target="_blank"
              rel="noreferrer"
              aria-disabled={!validPhone}
              className={`grid h-13 place-items-center rounded-xl bg-ink px-5 font-bold text-counter ${
                validPhone ? "" : "pointer-events-none opacity-35"
              }`}
            >
              Enviar
            </a>
          </div>
        </div>
      )}

      <div className="sticky bottom-0 -mx-5 mt-3 bg-shelf px-5 py-3">
        <button
          ref={nextRef}
          type="button"
          onClick={onNext}
          className="h-16 w-full rounded-xl bg-sign font-display text-3xl font-black tracking-wide text-on-sign uppercase transition-colors hover:bg-sign-pressed active:bg-sign-pressed"
        >
          Nueva venta
        </button>
      </div>
    </div>
  );
}
