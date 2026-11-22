"use client";

import { Plus, Trash2 } from "lucide-react";
import { useRef, useState, type FormEvent } from "react";
import { centsToText, parseSerials, thousandthsToText, toCents, toThousandths, totalCost, unitLabels, ONE_UNIT, type StockUnit } from "@/domain/inventory";
import { api, ApiError, errorMessage, newIdempotencyKey, type BusinessCapability, type ProductDetail, type ProductRequest } from "@/lib/api";
import { Chips, FormProblem, PrimaryButton, TextField } from "./controls";
import { VariantAxes } from "./variant-axes";
import { axesFrom, buildCombinations, combinationKey, combinations, MAX_COMBINATIONS, type Axis, type Combination } from "@/domain/variants";

interface PresentationRow {
  key: string;
  id?: string;
  name: string;
  contains: string;
  price: string;
  barcode: string;
}

interface VariantRow {
  key: string;
  id?: string;
  name: string;
  barcode: string;
}

interface ProductFormProps {
  businessId: string;
  product: ProductDetail | null;
  capabilities: BusinessCapability[];
  lines: string[];
  canSetOpeningStock: boolean;
  canSeeCosts: boolean;
  branchId: string | null;
  /** What a new product starts with, such as an item sold before it was registered. */
  start?: { name: string; priceCents: number };
  onSaved: (productId: string) => void;
}

type Control = "NONE" | "LOT" | "SERIAL";

let nextRow = 0;
const rowKey = () => `row-${(nextRow += 1)}`;

export function ProductForm({ businessId, product, capabilities, lines, canSetOpeningStock, canSeeCosts, branchId, start, onSaved }: ProductFormProps) {
  const has = (capability: BusinessCapability) => capabilities.includes(capability);
  const locked = product?.hasMovements ?? false;
  const [kind, setKind] = useState(product?.kind ?? "PRODUCT");
  const [name, setName] = useState(product?.name ?? start?.name ?? "");
  const [brand, setBrand] = useState(product?.brand ?? "");
  const [lineName, setLineName] = useState(product?.lineName ?? "");
  const [unit, setUnit] = useState<StockUnit>(product?.unit ?? "UNIT");
  const [control, setControl] = useState<Control>(product?.tracking ?? "NONE");
  const [imei, setImei] = useState(product?.serialKind === "IMEI");
  const [minimum, setMinimum] = useState(product && product.minimumStock > 0 ? thousandthsToText(product.minimumStock) : "");
  const [warranty, setWarranty] = useState(product?.warrantyMonths ? String(product.warrantyMonths) : "");
  const [compatibility, setCompatibility] = useState(product?.compatibility ?? "");
  const [prescription, setPrescription] = useState(product?.requiresPrescription ?? false);
  const [controlled, setControlled] = useState(product?.controlled ?? false);
  const [presentations, setPresentations] = useState<PresentationRow[]>(() =>
    product
      ? product.presentations.map((item) => ({
          key: item.id,
          id: item.id,
          name: item.name,
          contains: thousandthsToText(item.factor),
          price: centsToText(item.priceCents),
          barcode: item.barcode ?? "",
        }))
      : [{ key: rowKey(), name: unitLabels.UNIT.name, contains: "1", price: start ? centsToText(start.priceCents) : "", barcode: "" }],
  );
  const savedAxes = product?.variantAxes ?? [];
  const [variants, setVariants] = useState<VariantRow[]>(() =>
    product && savedAxes.length === 0 && product.variants.length > 1 ? product.variants.map((item) => ({ key: item.id, id: item.id, name: item.name, barcode: item.barcode ?? "" })) : [],
  );
  // Sizes and colors are the default way; a free list stays for products made before, or things that are neither.
  const [variantMode, setVariantMode] = useState<"AXES" | "LIST">(product && savedAxes.length === 0 && product.variants.length > 1 ? "LIST" : "AXES");
  const [axes, setAxes] = useState<Axis[]>(() => (savedAxes.length > 0 ? axesFrom(savedAxes, product?.variants ?? []) : []));
  const [existing] = useState<Combination[]>(() =>
    savedAxes.length > 0
      ? (product?.variants ?? []).map((item) => ({ key: combinationKey(item.values ?? []), id: item.id, values: item.values ?? [], name: item.name, barcode: item.barcode ?? "" }))
      : [],
  );
  // On an edit, the combinations the product never had start switched off, so saving does not create them.
  const [off, setOff] = useState<Set<string>>(() => {
    const kept = new Set(existing.map((item) => item.key));
    return new Set(combinations(axes).map(combinationKey).filter((key) => existing.length > 0 && !kept.has(key)));
  });
  const [barcodes, setBarcodes] = useState<Record<string, string>>({});
  const built = buildCombinations(axes, existing, off).map((item) => (item.key in barcodes ? { ...item, barcode: barcodes[item.key] } : item));
  const usesAxes = variantMode === "AXES" && built.length > 0;
  const [openingQuantity, setOpeningQuantity] = useState("");
  const [openingCost, setOpeningCost] = useState("");
  const [openingLot, setOpeningLot] = useState("");
  const [openingExpiry, setOpeningExpiry] = useState("");
  const [openingSerials, setOpeningSerials] = useState("");
  const [nameError, setNameError] = useState<string>();
  const [priceError, setPriceError] = useState<string>();
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [productKey] = useState(newIdempotencyKey);
  const [openingKey] = useState(newIdempotencyKey);
  const createdId = useRef<string | null>(null);

  const service = kind === "SERVICE";
  const serial = control === "SERIAL";
  const multipleVariants = usesAxes ? built.length > 1 : variants.length > 1;
  const showOpening = !product && !service && canSetOpeningStock && branchId !== null && !multipleVariants;

  const changeUnit = (next: StockUnit) => {
    setPresentations((rows) => rows.map((row, index) => (index === 0 && row.name === unitLabels[unit].name ? { ...row, name: unitLabels[next].name } : row)));
    setUnit(next);
  };

  const changePresentation = (key: string, change: Partial<PresentationRow>) =>
    setPresentations((rows) => rows.map((row) => (row.key === key ? { ...row, ...change } : row)));
  const changeVariant = (key: string, change: Partial<VariantRow>) => setVariants((rows) => rows.map((row) => (row.key === key ? { ...row, ...change } : row)));

  const buildRequest = (): ProductRequest | null => {
    if (variantMode === "AXES" && built.length > MAX_COMBINATIONS) {
      setProblem(`Son ${built.length} combinaciones. El máximo es ${MAX_COMBINATIONS}.`);
      return null;
    }
    const rows = presentations.map((row) => ({ row, factor: toThousandths(row.contains), priceCents: toCents(row.price) }));
    if (rows.some((item) => item.priceCents === null)) {
      setPriceError("Escribe el precio de venta.");
      return null;
    }
    if (rows.some((item) => !item.factor)) {
      setPriceError("Escribe cuánto contiene cada presentación.");
      return null;
    }
    return {
      kind,
      name: name.trim(),
      brand: brand.trim() || undefined,
      lineName: lineName.trim() || undefined,
      unit: service ? "UNIT" : unit,
      tracking: service ? "NONE" : control,
      serialKind: serial ? (imei ? "IMEI" : "GENERIC") : undefined,
      minimumStock: service ? 0 : (toThousandths(minimum) ?? 0),
      warrantyMonths: warranty ? Number(warranty) : undefined,
      compatibility: compatibility.trim() || undefined,
      requiresPrescription: !service && (prescription || controlled),
      controlled: !service && controlled,
      ...(usesAxes
        ? {
            variantAxes: axes.filter((axis) => axis.name.trim() && axis.values.length > 0).map((axis) => axis.name.trim()),
            variants: built.map((item) => ({ id: item.id, values: item.values, barcode: item.barcode.trim() || undefined })),
          }
        : {
            variants: variants.length > 0 ? variants.map((row) => ({ id: row.id, name: row.name.trim(), barcode: row.barcode.trim() || undefined })) : undefined,
          }),
      presentations: rows.map(({ row, factor, priceCents }) => ({
        id: row.id,
        name: row.name.trim(),
        factor: factor as number,
        priceCents: priceCents as number,
        barcode: row.barcode.trim() || undefined,
      })),
    };
  };

  const recordOpening = async (productId: string) => {
    const serials = serial ? parseSerials(openingSerials) : [];
    const quantity = serial ? serials.length * ONE_UNIT : (toThousandths(openingQuantity) ?? 0);
    if (quantity === 0 || !branchId) return;
    const unitCost = toCents(openingCost);
    await api.recordStock(
      businessId,
      {
        productId,
        branchId,
        action: "OPENING",
        quantity,
        totalCostCents: unitCost === null ? undefined : totalCost(unitCost, quantity),
        lotCode: control === "LOT" ? openingLot.trim() || undefined : undefined,
        expiresOn: control === "LOT" ? openingExpiry || undefined : undefined,
        serials: serial ? serials : undefined,
      },
      openingKey,
    );
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setNameError(undefined);
    setPriceError(undefined);
    setProblem(null);
    if (!name.trim()) {
      setNameError("Escribe el nombre.");
      return;
    }
    const request = buildRequest();
    if (!request) return;
    if (showOpening && control === "LOT" && openingQuantity.trim() && !openingLot.trim() && !openingExpiry) {
      setProblem("Escribe la fecha de vencimiento o el lote de lo que tienes ahora.");
      return;
    }
    setBusy(true);
    try {
      if (product) {
        await api.updateProduct(businessId, product.id, { version: product.version, product: request });
        onSaved(product.id);
        return;
      }
      createdId.current ??= (await api.createProduct(businessId, request, productKey)).id;
      if (showOpening) await recordOpening(createdId.current);
      onSaved(createdId.current);
    } catch (failure) {
      if (failure instanceof ApiError && failure.code === "PRODUCT_NAME_TAKEN") setNameError(failure.message);
      else setProblem(errorMessage(failure));
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} className="space-y-5 p-5" noValidate>
      {(has("SERVICES") || service) && !locked && (
        <Chips
          legend="¿Qué vas a registrar?"
          value={kind}
          onChange={setKind}
          options={[
            { value: "PRODUCT", label: "Producto" },
            { value: "SERVICE", label: "Servicio" },
          ]}
        />
      )}

      <TextField label="Nombre" value={name} onChange={(event) => setName(event.target.value)} maxLength={120} autoComplete="off" error={nameError} />

      <div className="grid gap-4 sm:grid-cols-2">
        <TextField label="Marca (opcional)" value={brand} onChange={(event) => setBrand(event.target.value)} maxLength={60} autoComplete="off" />
        <div>
          <TextField label="Línea (opcional)" value={lineName} onChange={(event) => setLineName(event.target.value)} maxLength={60} list="product-lines" autoComplete="off" />
          <datalist id="product-lines">
            {lines.map((line) => (
              <option key={line} value={line} />
            ))}
          </datalist>
        </div>
      </div>

      {!service && (has("WEIGHT_AND_MEASURE") || unit !== "UNIT") && (
        <Chips
          legend="¿Cómo lo cuentas?"
          value={unit}
          onChange={changeUnit}
          options={(Object.keys(unitLabels) as StockUnit[]).map((value) => ({
            value,
            label: value === "UNIT" ? "Por unidad" : `Por ${unitLabels[value].name.toLowerCase()}`,
            disabled: locked || serial,
          }))}
        />
      )}

      <section aria-label="Precios de venta" className="space-y-3">
        {presentations.map((row, index) => (
          <div key={row.key} className={index > 0 || presentations.length > 1 ? "space-y-3 rounded-lg border border-rule p-3" : "space-y-3"}>
            {(has("SALE_PRESENTATIONS") || presentations.length > 1) && (
              <div className="grid grid-cols-[minmax(0,1fr)_6.5rem] gap-3">
                <TextField
                  label="Se vende como"
                  value={row.name}
                  onChange={(event) => changePresentation(row.key, { name: event.target.value })}
                  maxLength={60}
                  autoComplete="off"
                />
                <TextField
                  label={`Contiene (${unitLabels[service ? "UNIT" : unit].short})`}
                  value={row.contains}
                  onChange={(event) => changePresentation(row.key, { contains: event.target.value })}
                  inputMode="decimal"
                  disabled={serial || service}
                />
              </div>
            )}
            <div className="grid gap-3 sm:grid-cols-2">
              <TextField
                label={presentations.length > 1 ? `Precio de ${row.name || "esta presentación"} (S/)` : "Precio de venta (S/)"}
                value={row.price}
                onChange={(event) => changePresentation(row.key, { price: event.target.value })}
                inputMode="decimal"
                placeholder="0.00"
                error={index === 0 ? priceError : undefined}
              />
              {!service && (
                <TextField label="Código de barras (opcional)" value={row.barcode} onChange={(event) => changePresentation(row.key, { barcode: event.target.value })} maxLength={32} autoComplete="off" />
              )}
            </div>
            {presentations.length > 1 && (
              <button
                type="button"
                onClick={() => setPresentations((rows) => rows.filter((item) => item.key !== row.key))}
                className="inline-flex h-11 items-center gap-1.5 font-semibold text-ink-soft hover:text-danger"
              >
                <Trash2 className="size-4" aria-hidden />
                Quitar presentación
              </button>
            )}
          </div>
        ))}
        {has("SALE_PRESENTATIONS") && !service && !serial && (
          <button
            type="button"
            onClick={() => setPresentations((rows) => [...rows, { key: rowKey(), name: "", contains: "", price: "", barcode: "" }])}
            className="inline-flex h-11 items-center gap-1.5 font-semibold text-notebook"
          >
            <Plus className="size-4" aria-hidden />
            Agregar otra presentación
          </button>
        )}
      </section>

      {!service && (
        <>
          {(has("EXPIRY_TRACKING") || has("SERIAL_NUMBERS") || control !== "NONE") && (
            <Chips
              legend="Control especial"
              value={control}
              onChange={(next) => {
                setControl(next);
                if (next === "SERIAL") changeUnit("UNIT");
              }}
              options={[
                { value: "NONE" as Control, label: "Ninguno", disabled: locked },
                ...(has("EXPIRY_TRACKING") || control === "LOT" ? [{ value: "LOT" as Control, label: "Vencimiento y lote", disabled: locked }] : []),
                ...(has("SERIAL_NUMBERS") || control === "SERIAL" ? [{ value: "SERIAL" as Control, label: "Número de serie", disabled: locked }] : []),
              ]}
            />
          )}
          {serial && (
            <label className="flex min-h-11 items-center gap-3 font-semibold">
              <input type="checkbox" className="size-5 accent-[var(--sign)]" checked={imei} disabled={locked} onChange={(event) => setImei(event.target.checked)} />
              Es un celular: revisar que el IMEI sea válido
            </label>
          )}

          {(has("VARIANTS") || variants.length > 0 || axes.length > 0) && !serial && (
            <section aria-label="Variantes" className="space-y-3">
              <p className="text-sm font-semibold text-ink">Tallas, colores u otras variantes</p>
              <Chips
                legend="Cómo las escribes"
                value={variantMode}
                onChange={setVariantMode}
                options={[
                  { value: "AXES", label: "Por talla y color" },
                  { value: "LIST", label: "Una lista con nombres" },
                ]}
              />
              {variantMode === "AXES" && (
                <VariantAxes
                  axes={axes.length > 0 ? axes : [{ name: "Talla", values: [] }]}
                  onAxes={setAxes}
                  off={off}
                  onOff={setOff}
                  built={built}
                  onBarcode={(key, barcode) => setBarcodes((current) => ({ ...current, [key]: barcode }))}
                />
              )}
              {variantMode === "LIST" && variants.map((row) => (
                <div key={row.key} className="grid grid-cols-[minmax(0,1fr)_minmax(0,1fr)_2.75rem] items-end gap-2">
                  <TextField label="Variante" value={row.name} onChange={(event) => changeVariant(row.key, { name: event.target.value })} maxLength={60} autoComplete="off" />
                  <TextField label="Código (opcional)" value={row.barcode} onChange={(event) => changeVariant(row.key, { barcode: event.target.value })} maxLength={32} autoComplete="off" />
                  <button
                    type="button"
                    aria-label={`Quitar ${row.name || "variante"}`}
                    onClick={() => setVariants((rows) => rows.filter((item) => item.key !== row.key))}
                    className="grid size-11 place-items-center rounded-lg text-ink-soft hover:text-danger"
                  >
                    <Trash2 className="size-4" aria-hidden />
                  </button>
                </div>
              ))}
              {variantMode === "LIST" && <button
                type="button"
                onClick={() => setVariants((rows) => [...rows, { key: rowKey(), name: "", barcode: "" }])}
                className="inline-flex h-11 items-center gap-1.5 font-semibold text-notebook"
              >
                <Plus className="size-4" aria-hidden />
                Agregar variante
              </button>}
            </section>
          )}

          <TextField
            label={`Avísame cuando queden (${unitLabels[unit].short})`}
            value={minimum}
            onChange={(event) => setMinimum(event.target.value)}
            inputMode="decimal"
            placeholder="Sin aviso"
          />

          {(has("WARRANTY") || warranty) && (
            <TextField label="Garantía en meses (opcional)" value={warranty} onChange={(event) => setWarranty(event.target.value.replace(/\D/g, "").slice(0, 3))} inputMode="numeric" />
          )}
          {(has("VEHICLE_COMPATIBILITY") || compatibility) && (
            <TextField
              label="Sirve para (opcional)"
              value={compatibility}
              onChange={(event) => setCompatibility(event.target.value)}
              maxLength={200}
              placeholder="Ejemplo: Honda CG 125, Bajaj Boxer 150"
            />
          )}
          {(has("PRESCRIPTIONS") || prescription) && (
            <label className="flex min-h-11 items-center gap-3 font-semibold">
              <input type="checkbox" className="size-5 accent-[var(--sign)]" checked={prescription} onChange={(event) => setPrescription(event.target.checked)} />
              Se vende solo con receta médica
            </label>
          )}
          {(has("PRESCRIPTIONS") || controlled) && (
            <label className="flex min-h-11 items-start gap-3 py-1">
              <input
                type="checkbox"
                className="mt-0.5 size-5 shrink-0 accent-[var(--sign)]"
                checked={controlled}
                onChange={(event) => {
                  setControlled(event.target.checked);
                  if (event.target.checked) setPrescription(true);
                }}
              />
              <span>
                <span className="block font-semibold">Medicamento controlado</span>
                <span className="block text-sm text-ink-soft">Su venta queda bloqueada hasta definir su control con un químico farmacéutico.</span>
              </span>
            </label>
          )}
        </>
      )}

      {showOpening && (
        <section aria-label="Stock inicial" className="space-y-3 border-t border-rule pt-4">
          <p className="font-semibold">¿Cuánto tienes ahora?</p>
          {serial ? (
            <div>
              <label htmlFor="opening-serials" className="block text-sm font-semibold">
                {imei ? "IMEI, uno por línea" : "Números de serie, uno por línea"}
              </label>
              <textarea
                id="opening-serials"
                value={openingSerials}
                onChange={(event) => setOpeningSerials(event.target.value)}
                rows={3}
                className="mt-1 w-full rounded-lg border border-rule-strong bg-shelf-raised px-3 py-2 font-mono text-sm outline-none focus:border-ink"
              />
            </div>
          ) : (
            <TextField
              label={`Cantidad (${unitLabels[unit].short})`}
              value={openingQuantity}
              onChange={(event) => setOpeningQuantity(event.target.value)}
              inputMode="decimal"
              placeholder="0"
            />
          )}
          {control === "LOT" && (
            <div className="grid gap-3 sm:grid-cols-2">
              <TextField label="Vence el" type="date" value={openingExpiry} onChange={(event) => setOpeningExpiry(event.target.value)} />
              <TextField label="Lote (opcional)" value={openingLot} onChange={(event) => setOpeningLot(event.target.value)} maxLength={60} autoComplete="off" />
            </div>
          )}
          {canSeeCosts && (
            <TextField
              label={`Te costó cada ${unitLabels[unit].name.toLowerCase()} (S/, opcional)`}
              value={openingCost}
              onChange={(event) => setOpeningCost(event.target.value)}
              inputMode="decimal"
              placeholder="0.00"
            />
          )}
        </section>
      )}

      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        {product ? "Guardar cambios" : "Guardar producto"}
      </PrimaryButton>
    </form>
  );
}
