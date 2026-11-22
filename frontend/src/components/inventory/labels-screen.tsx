"use client";

import { Printer, ScanBarcode } from "lucide-react";
import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { AccessBar } from "@/components/access/session-gate";
import { Loading, Page, PageHeader } from "@/components/ui/page";
import { barcodeModules } from "@/domain/barcode";
import { formatMoney } from "@/domain/money";
import { api, errorMessage, type ProductDetail } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { FormProblem } from "./controls";

type Format = "SHEET" | "ROLL";

const FORMATS: { value: Format; label: string; detail: string }[] = [
  { value: "SHEET", label: "Hoja A4", detail: "3 × 8 etiquetas adhesivas de 70 × 37 mm" },
  { value: "ROLL", label: "Rollo", detail: "Impresora de etiquetas, 50 × 25 mm" },
];

/** Enough for a full delivery; more at once would freeze a modest phone. */
const MAX_LABELS = 1000;

export function LabelsScreen({ productId }: { productId: string | null }) {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && productId ? (
        <Labels key={`${business.id}|${productId}`} businessId={business.id} businessName={business.tradeName} productId={productId} />
      ) : (
        <main className="mx-auto max-w-3xl px-4 py-8 text-ink-soft">Abre las etiquetas desde la ficha de un producto.</main>
      )}
    </div>
  );
}

function Labels({ businessId, businessName, productId }: { businessId: string; businessName: string; productId: string }) {
  const [product, setProduct] = useState<ProductDetail | null>(null);
  const [counts, setCounts] = useState<Record<string, string>>({});
  const [format, setFormat] = useState<Format>("SHEET");
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    let active = true;
    api.product(businessId, productId).then(
      (loaded) => {
        if (!active) return;
        setProduct(loaded);
        // One label per piece in stock is what a new delivery needs; the owner changes it in a tap.
        setCounts((current) => Object.fromEntries(loaded.variants.map((variant) => [variant.id, current[variant.id] ?? String(Math.max(0, Math.min(100, Math.round(variant.stock / 1000))))])));
      },
      (reason: unknown) => active && setProblem(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, productId, revision]);

  if (!product) return <Page>{problem ? <FormProblem message={problem} /> : <Loading />}</Page>;

  const price = product.presentations[0]?.priceCents ?? 0;
  const single = product.variants.length === 1;
  const fallback = single ? (product.presentations.find((item) => item.barcode)?.barcode ?? null) : null;
  const codeOf = (variant: ProductDetail["variants"][number]) => variant.barcode ?? fallback;
  const missing = product.variants.filter((variant) => !codeOf(variant)).length;
  const labels = product.variants.flatMap((variant) => {
    const code = codeOf(variant);
    const count = Number(counts[variant.id] || 0);
    return code ? Array.from({ length: count }, (_, index) => ({ key: `${variant.id}-${index}`, name: single ? null : variant.name, code })) : [];
  });
  const asked = labels.length;
  labels.length = Math.min(asked, MAX_LABELS);
  const total = labels.length;

  const generate = async () => {
    setBusy(true);
    setProblem(null);
    try {
      await api.assignBarcodes(businessId, productId);
      setRevision((value) => value + 1);
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Page>
      {/* Declared after the receipt's page size, so this screen prints on the paper chosen here. */}
      <style>{`@media print { @page { size: ${format === "SHEET" ? "A4" : "50mm 25mm"}; margin: 0; } body > :not(#printable-labels) { display: none !important; } } @media screen { #printable-labels { display: none; } }`}</style>
      {/* Printed on its own, outside the page layout, so hidden screens never add blank pages. */}
      {createPortal(
        <div id="printable-labels" className={format === "SHEET" ? "label-sheet" : "label-roll"}>
          {labels.map((label) => (
            <Label key={label.key} businessName={businessName} product={product.name} variant={label.name} price={formatMoney(price)} code={label.code} />
          ))}
        </div>,
        document.body,
      )}
      <PageHeader area="Productos" title="Etiquetas" lead={`${product.name} · ${formatMoney(price)}`} />

      <div className="mt-6 grid gap-8 lg:grid-cols-[minmax(0,22rem)_minmax(0,1fr)]">
        <div className="space-y-6">
          {missing > 0 && (
            <div className="rounded-xl border border-rule bg-shelf p-4">
              <p className="font-semibold">{missing === 1 ? "1 variante no tiene código" : `${missing} variantes no tienen código`}</p>
              <p className="mt-1 text-sm text-ink-soft">El sistema les crea uno propio que empieza en 20. Nunca choca con un código de fábrica y se lee con cualquier lector.</p>
              <button
                type="button"
                disabled={busy}
                onClick={() => void generate()}
                className="mt-3 inline-flex h-11 items-center gap-2 rounded-xl bg-ink px-4 font-semibold text-counter disabled:opacity-60"
              >
                <ScanBarcode className="size-4" aria-hidden />
                {busy ? "Creando…" : "Crear los códigos que faltan"}
              </button>
            </div>
          )}
          <FormProblem message={problem} />

          <fieldset>
            <legend className="text-sm font-semibold">Dónde imprimes</legend>
            <div className="mt-2 grid gap-2">
              {FORMATS.map((option) => (
                <label key={option.value} className={`flex cursor-pointer items-start gap-3 rounded-xl border p-3 ${format === option.value ? "border-ink" : "border-rule"}`}>
                  <input type="radio" name="format" className="mt-1 accent-[var(--sign)]" checked={format === option.value} onChange={() => setFormat(option.value)} />
                  <span>
                    <span className="block font-semibold">{option.label}</span>
                    <span className="block text-sm text-ink-soft">{option.detail}</span>
                  </span>
                </label>
              ))}
            </div>
          </fieldset>

          <fieldset>
            <legend className="text-sm font-semibold">Cuántas de cada una</legend>
            <ul className="mt-2 divide-y divide-rule-soft rounded-xl border border-rule">
              {product.variants.map((variant) => (
                <li key={variant.id} className="flex items-center justify-between gap-3 px-3 py-2">
                  <span className="min-w-0">
                    <span className="block truncate font-semibold">{single ? product.name : variant.name}</span>
                    <span className="block font-mono text-xs text-ink-soft">{codeOf(variant) ?? "Sin código"}</span>
                  </span>
                  <input
                    aria-label={`Etiquetas de ${variant.name}`}
                    inputMode="numeric"
                    disabled={!codeOf(variant)}
                    value={counts[variant.id] ?? ""}
                    onChange={(event) => setCounts((current) => ({ ...current, [variant.id]: event.target.value.replace(/\D/g, "").slice(0, 3) }))}
                    className="h-11 w-16 rounded-lg border border-rule bg-shelf-raised text-center font-mono text-base tabular disabled:opacity-40"
                  />
                </li>
              ))}
            </ul>
          </fieldset>

          {asked > MAX_LABELS && <p className="text-sm text-warn">Se imprimen {MAX_LABELS} por vez. Imprime el resto después.</p>}
          <button
            type="button"
            disabled={total === 0}
            onClick={() => window.print()}
            className="inline-flex h-13 w-full items-center justify-center gap-2 rounded-xl bg-sign font-semibold text-on-sign hover:bg-sign-pressed disabled:opacity-50"
          >
            <Printer className="size-5" aria-hidden />
            Imprimir {total === 1 ? "1 etiqueta" : `${total} etiquetas`}
          </button>
        </div>

        <section aria-label="Vista previa" className="min-w-0">
          <p className="mb-2 text-sm text-ink-soft">Vista previa</p>
          <div className="overflow-auto rounded-xl border border-rule bg-well p-4">
            <div id="label-preview" className={format === "SHEET" ? "label-sheet" : "label-roll"}>
              {labels.map((label) => (
                <Label key={label.key} businessName={businessName} product={product.name} variant={label.name} price={formatMoney(price)} code={label.code} />
              ))}
            </div>
          </div>
        </section>
      </div>
    </Page>
  );
}

/** One label: who sells it, what it is, the size and color large, the price, and a code a scanner reads. */
function Label({ businessName, product, variant, price, code }: { businessName: string; product: string; variant: string | null; price: string; code: string }) {
  return (
    <div className="label">
      <p className="label-shop">{businessName}</p>
      <p className="label-name">{product}</p>
      <div className="label-row">
        {variant && <p className="label-variant">{variant}</p>}
        <p className="label-price">{price}</p>
      </div>
      <Barcode code={code} />
    </div>
  );
}

function Barcode({ code }: { code: string }) {
  const drawn = barcodeModules(code);
  if (!drawn) return <p className="label-code">{code}</p>;
  // Quiet zones of ten modules on each side, so scanners find the start.
  const width = drawn.modules.length + 20;
  const bars: { x: number; w: number }[] = [];
  for (let index = 0; index < drawn.modules.length; index++) {
    if (drawn.modules[index] !== "1") continue;
    const last = bars[bars.length - 1];
    if (last && last.x + last.w === index + 10) last.w += 1;
    else bars.push({ x: index + 10, w: 1 });
  }
  return (
    <figure className="label-barcode">
      <svg viewBox={`0 0 ${width} 30`} preserveAspectRatio="none" role="img" aria-label={`Código ${drawn.text}`}>
        {bars.map((bar) => (
          <rect key={bar.x} x={bar.x} y={0} width={bar.w} height={30} fill="#000" />
        ))}
      </svg>
      <figcaption className="label-code">{drawn.text}</figcaption>
    </figure>
  );
}
