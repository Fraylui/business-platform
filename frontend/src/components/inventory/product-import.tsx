"use client";

import { Download, FileSpreadsheet, LoaderCircle } from "lucide-react";
import { useRef, useState } from "react";
import { formatMoney } from "@/domain/money";
import { decodeSheet, importTemplate } from "@/domain/product-import";
import { api, errorMessage, newIdempotencyKey, type ImportPreview } from "@/lib/api";
import { FormProblem } from "./controls";

const STATUS: Record<ImportPreview["rows"][number]["status"], { label: string; tone: string }> = {
  NEW: { label: "Nuevo", tone: "bg-stamp-wash text-stamp" },
  DUPLICATE: { label: "Ya está", tone: "bg-well text-ink-soft" },
  ERROR: { label: "Error", tone: "bg-danger/10 text-danger" },
};

/**
 * Loads many products at once from the sheet a business keeps in Excel: download the template, fill it, choose the file,
 * check what each row will do, and only then import. Rows already in the catalog are skipped; any error stops the import.
 */
export function ProductImport({ businessId, branchId, onDone }: { businessId: string; branchId: string | null; onDone: (created: number) => void }) {
  const [content, setContent] = useState<string | null>(null);
  const [fileName, setFileName] = useState("");
  const [preview, setPreview] = useState<ImportPreview | null>(null);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const key = useRef<string | null>(null);
  const input = useRef<HTMLInputElement>(null);

  const download = () => {
    const url = URL.createObjectURL(new Blob([importTemplate()], { type: "text/csv;charset=utf-8" }));
    const link = document.createElement("a");
    link.href = url;
    link.download = "plantilla-productos.csv";
    link.click();
    // Some browsers cancel a download whose address is released in the same moment.
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  const choose = async (file: File | undefined) => {
    if (!file) return;
    setBusy(true);
    setProblem(null);
    setPreview(null);
    key.current = null;
    try {
      if (file.size > 1_000_000) throw new Error("El archivo es muy grande. Divídelo en partes de hasta 2 000 productos.");
      const text = decodeSheet(await file.arrayBuffer());
      setFileName(file.name);
      setContent(text);
      setPreview(await api.previewProductImport(businessId, branchId, text));
    } catch (reason) {
      setProblem(reason instanceof Error && !("code" in reason) ? reason.message : errorMessage(reason));
    } finally {
      setBusy(false);
      if (input.current) input.current.value = "";
    }
  };

  const confirm = async () => {
    if (!content || !branchId) return;
    setBusy(true);
    setProblem(null);
    key.current ??= newIdempotencyKey();
    try {
      const result = await api.importProducts(businessId, branchId, content, key.current);
      onDone(result.created);
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-6">
      <ol className="space-y-4">
        <Step number={1} title="Descarga la plantilla" detail="Ábrela en Excel. Solo Nombre y Precio son obligatorios; la unidad puede ser und, kg, l o m.">
          <button type="button" onClick={download} className="inline-flex h-10 items-center gap-2 rounded-lg border border-rule bg-shelf-raised px-3 text-sm font-medium hover:border-rule-strong">
            <Download className="size-4" aria-hidden />
            Descargar plantilla
          </button>
        </Step>
        <Step number={2} title="Llénala y guárdala como CSV" detail="Da formato de Texto a la columna Código de barras antes de escribir, para que Excel no lo cambie. Luego: Archivo › Guardar como › CSV UTF-8. Hasta 2 000 productos por archivo.">
          <label className="inline-flex h-10 cursor-pointer items-center gap-2 rounded-lg bg-ink px-3 text-sm font-semibold text-counter has-[:disabled]:opacity-60">
            {busy && !preview ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <FileSpreadsheet className="size-4" aria-hidden />}
            {fileName ? "Elegir otro archivo" : "Elegir archivo"}
            <input ref={input} type="file" accept=".csv,text/csv" className="sr-only" disabled={busy} onChange={(event) => void choose(event.target.files?.[0])} />
          </label>
          {fileName && <p className="mt-2 truncate text-sm text-ink-soft">{fileName}</p>}
        </Step>
      </ol>

      <FormProblem message={problem} />

      {preview && (
        <section aria-label="Lo que se importará" className="space-y-3">
          <p className="text-sm">
            <strong>{preview.newCount}</strong> {preview.newCount === 1 ? "nuevo" : "nuevos"} · {preview.duplicateCount} ya {preview.duplicateCount === 1 ? "está" : "están"} ·{" "}
            <span className={preview.errorCount > 0 ? "font-semibold text-danger" : ""}>
              {preview.errorCount} con error
            </span>
          </p>
          <ul className="max-h-80 divide-y divide-rule-soft overflow-y-auto rounded-xl border border-rule">
            {preview.rows.map((row) => (
              <li key={row.line} className="flex items-start gap-3 px-3 py-2.5">
                <span className="w-8 shrink-0 pt-0.5 font-mono text-xs text-ink-faint tabular">{row.line}</span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-medium">{row.name || "—"}</span>
                  {row.message && <span className={`block text-[13px] ${row.status === "ERROR" ? "text-danger" : "text-ink-soft"}`}>{row.message}</span>}
                </span>
                {row.priceCents != null && <span className="shrink-0 font-mono text-sm tabular">{formatMoney(row.priceCents)}</span>}
                <span className={`shrink-0 rounded-full px-2 py-0.5 text-xs font-medium ${STATUS[row.status].tone}`}>{STATUS[row.status].label}</span>
              </li>
            ))}
          </ul>
          {preview.errorCount > 0 ? (
            <p className="text-sm text-ink-mid">Corrige las filas con error en Excel, guarda y vuelve a elegir el archivo.</p>
          ) : (
            <button
              type="button"
              disabled={busy || preview.newCount === 0 || !branchId}
              onClick={() => void confirm()}
              className="flex h-12 w-full items-center justify-center gap-2 rounded-xl bg-sign font-semibold text-on-sign transition-colors hover:bg-sign-pressed disabled:opacity-60"
            >
              {busy && <LoaderCircle className="size-4 animate-spin" aria-hidden />}
              {preview.newCount === 0 ? "No hay productos nuevos" : `Importar ${preview.newCount} ${preview.newCount === 1 ? "producto" : "productos"}`}
            </button>
          )}
        </section>
      )}
    </div>
  );
}

function Step({ number, title, detail, children }: { number: number; title: string; detail: string; children: React.ReactNode }) {
  return (
    <li className="flex gap-3">
      <span className="grid size-7 shrink-0 place-items-center rounded-full bg-well font-mono text-sm font-semibold">{number}</span>
      <div className="min-w-0 space-y-2">
        <div>
          <p className="font-semibold">{title}</p>
          <p className="text-sm text-ink-soft">{detail}</p>
        </div>
        {children}
      </div>
    </li>
  );
}
