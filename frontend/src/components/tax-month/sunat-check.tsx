"use client";

import { FileUp } from "lucide-react";
import { useEffect, useRef, useState, type ChangeEvent } from "react";
import { FormProblem } from "@/components/inventory/controls";
import { Section } from "@/components/ui/page";
import { formatDate } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import { periodName } from "@/domain/tax-month";
import { api, errorMessage, type SunatCheck as Check, type SunatLine } from "@/lib/api";

const DOC_NAMES: Record<string, string> = { "01": "Factura", "03": "Boleta", "07": "Nota de crédito", "08": "Nota de débito" };

/** Reads a file the owner picked as base64, without the data-URL prefix. */
function base64Of(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result).replace(/^data:[^,]*,/, ""));
    reader.onerror = () => reject(new Error("No se pudo leer el archivo."));
    reader.readAsDataURL(file);
  });
}

/** Comparing the month with SUNAT's SIRE proposal: a paid extra; without it, a short word on what it does. */
export function SunatCheck({ businessId }: { businessId: string }) {
  const [enabled, setEnabled] = useState<boolean | null>(null);
  const [check, setCheck] = useState<Check | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const input = useRef<HTMLInputElement>(null);

  useEffect(() => {
    let active = true;
    api.capabilities(businessId).then(
      (value) => active && setEnabled(value.enabled.includes("SUNAT_CHECK")),
      () => active && setEnabled(false),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  if (enabled === null) return null;
  if (!enabled) {
    return (
      <Section title="Comparar con SUNAT" note="Extra pagado">
        <p className="max-w-xl text-[14px] text-ink-mid">
          Sube la propuesta del SIRE y te mostramos las facturas a tu RUC que no registraste, las compras que SUNAT no reconoce y los
          montos que no cuadran. Pídelo a la plataforma para activarlo.
        </p>
      </Section>
    );
  }

  const pick = async (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file) return;
    setFailure(null);
    if (file.size > 5 * 1024 * 1024) {
      setFailure("El archivo pesa más de 5 MB. Descarga solo el mes que quieres comparar.");
      return;
    }
    setBusy(true);
    try {
      setCheck(await api.sunatCheck(businessId, file.name, await base64Of(file)));
    } catch (error) {
      setCheck(null);
      setFailure(errorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Section
      title="Comparar con SUNAT"
      note="Descarga la propuesta del registro de compras o de ventas en el portal SIRE (TXT o ZIP) y súbela aquí. El archivo no se guarda."
    >
      <input ref={input} type="file" accept=".txt,.zip" className="sr-only" aria-label="Archivo del SIRE" onChange={(event) => void pick(event)} />
      <button
        type="button"
        disabled={busy}
        onClick={() => input.current?.click()}
        className="inline-flex h-10 items-center gap-2 rounded-lg border border-rule bg-shelf-raised px-3 text-sm font-medium hover:border-rule-strong disabled:opacity-60"
      >
        <FileUp className="size-4" aria-hidden />
        {busy ? "Comparando…" : "Subir archivo del SIRE"}
      </button>
      <div className="mt-4">
        <FormProblem message={failure} />
      </div>
      {check && <Result check={check} />}
    </Section>
  );
}

function Result({ check }: { check: Check }) {
  const purchases = check.book === "RCE";
  const result = check.result;
  return (
    <div className="mt-6 space-y-8" aria-label="Resultado de la comparación">
      <p className="font-medium first-letter:uppercase">
        {purchases ? "Registro de compras" : "Registro de ventas"} de {periodName(check.period)}: coinciden {result.matched} de{" "}
        {result.sunatCount} comprobantes de SUNAT.
      </p>
      <dl className="grid max-w-xl grid-cols-2 gap-4 text-[14px]">
        <div>
          <dt className="text-ink-soft">Total según SUNAT</dt>
          <dd className="font-display text-xl font-semibold tabular-nums">{formatMoney(result.sunatTotalCents)}</dd>
        </div>
        <div>
          <dt className="text-ink-soft">Total registrado aquí</dt>
          <dd className="font-display text-xl font-semibold tabular-nums">{formatMoney(result.recordedTotalCents)}</dd>
        </div>
      </dl>
      <Lines
        title={purchases ? "Facturas a tu RUC que no registraste" : "Comprobantes que SUNAT tiene y el sistema no"}
        note={purchases ? "Puede ser un gasto que olvidaste anotar o una factura que no es tuya: revísalas." : "Revisa si se emitieron desde otro sistema."}
        lines={result.onlyInSunat}
        total={result.onlyInSunatCount}
      />
      <Lines
        title={purchases ? "Compras registradas que SUNAT no tiene" : "Comprobantes emitidos que SUNAT no tiene"}
        note={purchases ? "SUNAT no te dará el crédito del IGV de estas compras: pide al proveedor que las envíe o revisa el número." : "Revisa en Ventas si fueron aceptados."}
        lines={result.onlyRecorded}
        total={result.onlyRecordedCount}
      />
      {result.differentTotals.length > 0 && (
        <section aria-label="Montos distintos">
          <h3 className="font-display text-[15px] font-semibold">Montos distintos</h3>
          <ul className="mt-2 divide-y divide-rule border-y border-rule text-[14px]">
            {result.differentTotals.map((difference) => (
              <li key={key(difference.sunat)} className="flex flex-wrap items-baseline justify-between gap-x-4 py-2.5">
                <span>{describe(difference.sunat)}</span>
                <span className="tabular-nums">
                  SUNAT {formatMoney(Math.abs(difference.sunat.totalCents))} · aquí {formatMoney(Math.abs(difference.recordedTotalCents))}
                </span>
              </li>
            ))}
          </ul>
        </section>
      )}
      {result.otherCurrencyCount > 0 && <p className="text-[13px] text-ink-soft">{result.otherCurrencyCount} comprobantes en otra moneda no se compararon por monto.</p>}
    </div>
  );
}

function Lines({ title, note, lines, total }: { title: string; note: string; lines: SunatLine[]; total: number }) {
  return (
    <section aria-label={title}>
      <h3 className="font-display text-[15px] font-semibold">
        {title} <span className="font-normal text-ink-soft">({total})</span>
      </h3>
      {total === 0 ? (
        <p className="mt-1 text-[13px] text-ink-soft">Nada por aquí.</p>
      ) : (
        <>
          <p className="mt-0.5 text-[13px] text-ink-soft">{note}</p>
          <ul className="mt-2 divide-y divide-rule border-y border-rule text-[14px]">
            {lines.map((line) => (
              <li key={key(line)} className="flex flex-wrap items-baseline justify-between gap-x-4 py-2.5">
                <span className="min-w-0">{describe(line)}</span>
                <span className="font-medium tabular-nums">{formatMoney(Math.abs(line.totalCents))}</span>
              </li>
            ))}
          </ul>
          {total > lines.length && <p className="mt-1 text-[13px] text-ink-soft">Y {total - lines.length} más.</p>}
        </>
      )}
    </section>
  );
}

function key(line: SunatLine) {
  return `${line.docType}-${line.series}-${line.number}-${line.counterpartDoc}`;
}

function describe(line: SunatLine) {
  const name = line.counterpartName || line.counterpartDoc;
  return `${formatDate(line.issued)} · ${DOC_NAMES[line.docType] ?? `Tipo ${line.docType}`} ${line.series}-${line.number}${name ? ` · ${name}` : ""}`;
}
