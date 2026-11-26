"use client";

import { Plus, Search, X } from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import { FormProblem, controlClass } from "@/components/inventory/controls";
import { SaveStatus, SettingsBlock } from "@/components/ui/settings";
import { formatMoney, parseMoney } from "@/domain/money";
import { api, errorMessage, type CustomerTypeView, type PresentationTiers, type SaleSettings } from "@/lib/api";

const MAX_TYPES = 10;
const MAX_PERCENT = 50;
const MAX_NAME = 40;

interface FixedRow {
  presentationId: string;
  label: string;
  normalPriceCents: number;
  text: string;
}

interface Draft {
  id: string | null;
  name: string;
  percent: string;
  fixed: FixedRow[];
}

const emptyDraft: Draft = { id: null, name: "", percent: "10", fixed: [] };

/**
 * Kinds of customer with their price, and how long a quote holds its prices. Shown only with the WHOLESALE extra on,
 * to whoever can configure the business.
 */
export function WholesaleSettings({ businessId }: { businessId: string }) {
  const [enabled, setEnabled] = useState(false);
  useEffect(() => {
    let active = true;
    api.capabilities(businessId).then(
      (value) => active && setEnabled(value.enabled.includes("WHOLESALE")),
      () => undefined,
    );
    return () => {
      active = false;
    };
  }, [businessId]);
  if (!enabled) return null;
  return (
    <>
      <CustomerTypes businessId={businessId} />
      <QuoteDays businessId={businessId} />
    </>
  );
}

function CustomerTypes({ businessId }: { businessId: string }) {
  const [types, setTypes] = useState<CustomerTypeView[] | null>(null);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [removing, setRemoving] = useState<string | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [version, setVersion] = useState(0);

  useEffect(() => {
    let active = true;
    api.customerTypes(businessId).then(
      (value) => active && setTypes(value),
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, version]);

  const remove = async (type: CustomerTypeView) => {
    setFailure(null);
    try {
      await api.deleteCustomerType(businessId, type.id);
      setRemoving(null);
      setVersion((value) => value + 1);
    } catch (reason) {
      setFailure(errorMessage(reason));
    }
  };

  const edit = (type: CustomerTypeView) =>
    setDraft({
      id: type.id,
      name: type.name,
      percent: String(type.percentOff),
      fixed: type.fixedPrices.map((price) => ({
        presentationId: price.presentationId,
        label: `${price.productName} · ${price.presentationName}`,
        normalPriceCents: price.normalPriceCents,
        text: (price.priceCents / 100).toFixed(2),
      })),
    });

  return (
    <SettingsBlock
      title="Tipos de cliente"
      note="Cada tipo paga su precio en toda la venta, como “Maestro de obra” o “Bodega”. Gana siempre el precio más bajo: nunca se suman descuentos."
    >
      {!types ? (
        failure ? <FormProblem message={failure} /> : <div className="h-24 animate-pulse rounded-xl bg-shelf" aria-label="Cargando tipos de cliente" />
      ) : (
        <div className="space-y-4">
          {types.length === 0 && !draft && (
            <p className="rounded-xl border border-dashed border-rule px-4 py-3 text-ink-mid">Aún no tienes tipos de cliente. Crea el primero y asígnalo en Clientes.</p>
          )}
          {types.length > 0 && (
            <ul className="divide-y divide-rule border-y border-rule">
              {types.map((type) => (
                <li key={type.id} className="flex flex-wrap items-center justify-between gap-3 py-3">
                  <span className="min-w-0">
                    <span className="block font-semibold">{type.name}</span>
                    <span className="block text-sm text-ink-soft">
                      {[
                        type.percentOff > 0 ? `${type.percentOff} % menos` : "Sin descuento general",
                        type.fixedPrices.length > 0 ? `${type.fixedPrices.length} ${type.fixedPrices.length === 1 ? "precio especial" : "precios especiales"}` : null,
                        `${type.customers} ${type.customers === 1 ? "cliente" : "clientes"}`,
                      ]
                        .filter(Boolean)
                        .join(" · ")}
                    </span>
                  </span>
                  {removing === type.id ? (
                    <span className="flex items-center gap-2">
                      <span className="text-sm text-ink-mid">{type.customers > 0 ? "Sus clientes vuelven al precio normal." : "¿Quitar este tipo?"}</span>
                      <button type="button" onClick={() => void remove(type)} className="h-11 rounded-lg bg-danger px-3 text-sm font-semibold text-counter">
                        Quitar
                      </button>
                      <button type="button" onClick={() => setRemoving(null)} className="h-11 rounded-lg px-3 text-sm font-semibold hover:bg-shelf">
                        No
                      </button>
                    </span>
                  ) : (
                    <span className="flex items-center gap-1">
                      <button type="button" onClick={() => edit(type)} className="h-11 rounded-lg px-3 text-sm font-semibold hover:bg-shelf">
                        Editar
                      </button>
                      <button type="button" onClick={() => setRemoving(type.id)} className="h-11 rounded-lg px-3 text-sm font-semibold text-danger hover:bg-shelf">
                        Quitar
                      </button>
                    </span>
                  )}
                </li>
              ))}
            </ul>
          )}
          {failure && types && <FormProblem message={failure} />}
          {draft ? (
            <TypeEditor
              businessId={businessId}
              draft={draft}
              onChange={setDraft}
              onDone={() => {
                setDraft(null);
                setVersion((value) => value + 1);
              }}
            />
          ) : (
            types.length < MAX_TYPES && (
              <button
                type="button"
                onClick={() => setDraft(emptyDraft)}
                className="flex h-12 items-center gap-2 rounded-xl border border-rule-strong px-4 font-semibold hover:border-ink"
              >
                <Plus className="size-4" aria-hidden />
                Nuevo tipo de cliente
              </button>
            )
          )}
        </div>
      )}
    </SettingsBlock>
  );
}

function TypeEditor({ businessId, draft, onChange, onDone }: { businessId: string; draft: Draft; onChange: (draft: Draft) => void; onDone: () => void }) {
  const [saving, setSaving] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const percent = Number(draft.percent);
  const name = draft.name.trim();
  const percentValid = draft.percent.trim() !== "" && Number.isInteger(percent) && percent >= 0 && percent <= MAX_PERCENT;
  const fixedProblem = draft.fixed.find((row) => {
    const cents = parseMoney(row.text);
    return cents === null || cents > row.normalPriceCents;
  });

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!name || !percentValid || fixedProblem) return;
    setSaving(true);
    setFailure(null);
    const input = { name, percentOff: percent, fixedPrices: draft.fixed.map((row) => ({ presentationId: row.presentationId, priceCents: parseMoney(row.text) ?? 0 })) };
    try {
      if (draft.id) await api.updateCustomerType(businessId, draft.id, input);
      else await api.createCustomerType(businessId, input);
      onDone();
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} className="space-y-4 rounded-2xl border border-rule bg-shelf-raised p-5 shadow-lift">
      <div className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_8rem]">
        <label className="block text-sm font-semibold">
          Nombre
          <input
            value={draft.name}
            maxLength={MAX_NAME}
            onChange={(event) => onChange({ ...draft, name: event.target.value })}
            placeholder="Maestro de obra"
            className={`${controlClass} mt-1`}
          />
        </label>
        <label className="block text-sm font-semibold">
          Descuento
          <span className="relative mt-1 block">
            <input
              inputMode="numeric"
              value={draft.percent}
              aria-invalid={!percentValid}
              onChange={(event) => onChange({ ...draft, percent: event.target.value.replace(/\D/g, "") })}
              className={`${controlClass} pr-8 text-right tabular`}
            />
            <span className="pointer-events-none absolute top-1/2 right-3 -translate-y-1/2 text-ink-soft">%</span>
          </span>
        </label>
      </div>
      {!percentValid && <p className="text-sm font-semibold text-danger">El descuento va de 0 a {MAX_PERCENT} %.</p>}

      <fieldset>
        <legend className="text-sm font-semibold">Precios especiales</legend>
        <p className="text-sm text-ink-soft">Para productos que este tipo paga a un precio fijo, más bajo que el normal.</p>
        {draft.fixed.length > 0 && (
          <ul className="mt-2 divide-y divide-rule border-y border-rule">
            {draft.fixed.map((row, index) => {
              const cents = parseMoney(row.text);
              const invalid = cents === null || cents > row.normalPriceCents;
              return (
                <li key={row.presentationId} className="flex items-center gap-3 py-2">
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-[15px] font-medium">{row.label}</span>
                    <span className="block font-mono text-xs text-ink-soft tabular">Normal {formatMoney(row.normalPriceCents)}</span>
                  </span>
                  <input
                    inputMode="decimal"
                    value={row.text}
                    aria-label={`Precio especial de ${row.label}`}
                    aria-invalid={invalid}
                    onChange={(event) => onChange({ ...draft, fixed: draft.fixed.map((item, position) => (position === index ? { ...item, text: event.target.value } : item)) })}
                    className={`${controlClass} h-11 max-w-24 text-right tabular`}
                  />
                  <button
                    type="button"
                    onClick={() => onChange({ ...draft, fixed: draft.fixed.filter((_, position) => position !== index) })}
                    aria-label={`Quitar precio especial de ${row.label}`}
                    className="grid size-11 place-items-center rounded-lg text-ink-soft hover:bg-shelf hover:text-ink"
                  >
                    <X className="size-4" aria-hidden />
                  </button>
                </li>
              );
            })}
          </ul>
        )}
        {fixedProblem && <p className="mt-1 text-sm font-semibold text-danger">Un precio especial no puede ser mayor que el precio normal.</p>}
        <PresentationFinder
          businessId={businessId}
          taken={draft.fixed.map((row) => row.presentationId)}
          onPick={(row) => onChange({ ...draft, fixed: [...draft.fixed, row] })}
        />
      </fieldset>

      {failure && <FormProblem message={failure} />}
      <div className="flex flex-wrap gap-2">
        <button
          type="submit"
          disabled={saving || !name || !percentValid || Boolean(fixedProblem)}
          className="h-12 rounded-xl bg-sign px-5 font-semibold text-on-sign disabled:opacity-50"
        >
          {saving ? "Guardando…" : draft.id ? "Guardar cambios" : "Crear tipo"}
        </button>
        <button type="button" onClick={onDone} className="h-12 rounded-xl px-4 font-semibold hover:bg-shelf">
          Cancelar
        </button>
      </div>
    </form>
  );
}

/** Searches a product, then lists its presentations so one can get a fixed price. */
function PresentationFinder({ businessId, taken, onPick }: { businessId: string; taken: string[]; onPick: (row: FixedRow) => void }) {
  const [typed, setTyped] = useState("");
  const [found, setFound] = useState<{ id: string; name: string }[]>([]);
  const [chosen, setChosen] = useState<{ name: string; presentations: PresentationTiers[] } | null>(null);
  const text = typed.trim();

  useEffect(() => {
    if (text.length < 2) return;
    let active = true;
    const timer = window.setTimeout(() => {
      api.products(businessId, { search: text }).then(
        (page) => active && setFound(page.items.slice(0, 6).map((item) => ({ id: item.id, name: item.name }))),
        () => active && setFound([]),
      );
    }, 180);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [businessId, text]);

  const choose = async (product: { id: string; name: string }) => {
    const presentations = await api.productTiers(businessId, product.id).catch(() => []);
    setChosen({ name: product.name, presentations });
    setTyped("");
    setFound([]);
  };

  return (
    <div className="mt-3">
      <div className="relative max-w-md">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-soft" aria-hidden />
        <input
          type="search"
          value={typed}
          onChange={(event) => setTyped(event.target.value)}
          aria-label="Buscar un producto para darle precio especial"
          placeholder="Agregar producto"
          autoComplete="off"
          className={`${controlClass} h-11 pl-9`}
        />
      </div>
      {text.length >= 2 && found.length > 0 && (
        <ul className="mt-1 max-w-md divide-y divide-rule rounded-xl border border-rule bg-shelf-raised shadow-lift">
          {found.map((product) => (
            <li key={product.id}>
              <button type="button" onClick={() => void choose(product)} className="block min-h-11 w-full px-3 py-2 text-left hover:bg-shelf">
                {product.name}
              </button>
            </li>
          ))}
        </ul>
      )}
      {chosen && (
        <div className="mt-2 max-w-md">
          <p className="text-sm text-ink-soft">{chosen.name}: elige la presentación</p>
          <div className="mt-1 flex flex-wrap gap-2">
            {chosen.presentations
              .filter((presentation) => !taken.includes(presentation.presentationId))
              .map((presentation) => (
                <button
                  key={presentation.presentationId}
                  type="button"
                  onClick={() => {
                    onPick({
                      presentationId: presentation.presentationId,
                      label: `${chosen.name} · ${presentation.name}`,
                      normalPriceCents: presentation.priceCents,
                      text: (presentation.priceCents / 100).toFixed(2),
                    });
                    setChosen(null);
                  }}
                  className="h-11 rounded-lg border border-rule-strong px-3 text-sm font-semibold hover:border-ink"
                >
                  {presentation.name} · <span className="font-mono tabular">{formatMoney(presentation.priceCents)}</span>
                </button>
              ))}
          </div>
        </div>
      )}
    </div>
  );
}

/** How many days a new quote keeps its prices: 7 by default, from 1 to 90. */
function QuoteDays({ businessId }: { businessId: string }) {
  const [settings, setSettings] = useState<SaleSettings | null>(null);
  const [text, setText] = useState("");
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    api.saleSettings(businessId).then(
      (value) => {
        if (!active) return;
        setSettings(value);
        setText(String(value.quoteValidDays));
      },
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  if (!settings) return failure ? <FormProblem message={failure} /> : null;
  const days = Number(text);
  const valid = Number.isInteger(days) && days >= 1 && days <= 90;

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!valid) return;
    setSaving(true);
    setSaved(false);
    setFailure(null);
    try {
      await api.changeSaleSettings(businessId, { ...settings, quoteValidDays: days });
      setSettings({ ...settings, quoteValidDays: days });
      setSaved(true);
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setSaving(false);
    }
  };

  return (
    <SettingsBlock title="Proformas" note="Cuántos días respeta una proforma sus precios. Después se cobra con los precios del día." aside={<SaveStatus saving={saving} saved={saved} />}>
      <form onSubmit={submit} className="flex flex-wrap items-end gap-3">
        <label className="block text-sm font-semibold">
          Válida por
          <span className="mt-1 flex items-center gap-2">
            <input
              inputMode="numeric"
              value={text}
              aria-invalid={!valid}
              onChange={(event) => setText(event.target.value.replace(/\D/g, ""))}
              className={`${controlClass} max-w-24 text-right tabular`}
            />
            <span className="font-normal text-ink-mid">días</span>
          </span>
        </label>
        <button type="submit" disabled={saving || !valid || days === settings.quoteValidDays} className="h-12 rounded-xl border border-rule-strong px-4 font-semibold hover:border-ink disabled:opacity-50">
          Guardar
        </button>
        {!valid && <p className="w-full text-sm font-semibold text-danger">Elige de 1 a 90 días.</p>}
        {failure && <FormProblem message={failure} />}
      </form>
    </SettingsBlock>
  );
}
