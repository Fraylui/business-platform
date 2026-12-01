"use client";

import { Plus, X } from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import { Chips, FormProblem } from "@/components/inventory/controls";
import { SaveStatus, SettingsBlock } from "@/components/ui/settings";
import { api, errorMessage, type Branch, type FoodSettings } from "@/lib/api";

type Rules = Required<FoodSettings>;

/** The settings as they come, with the defaults the server also uses for anything missing. */
function rulesOf(settings: FoodSettings): Rules {
  return {
    stockMoment: settings.stockMoment ?? "ON_CHARGE",
    splitBill: settings.splitBill ?? true,
    openOrdersAtClose: settings.openOrdersAtClose ?? "WARN",
    takeawayName: settings.takeawayName ?? "OPTIONAL",
  };
}

const FOOD_ABILITIES = ["TABLE_SERVICE", "TAKEAWAY_ORDERS", "KITCHEN_SCREEN", "KITCHEN_TICKET", "RECIPES"];

/** How the food business works. Each rule is the business's to choose; the defaults serve without touching anything. */
export function FoodSettingsBlock({ businessId }: { businessId: string }) {
  const [form, setForm] = useState<Rules | null>(null);
  const [usesTables, setUsesTables] = useState(false);
  const [branches, setBranches] = useState<Branch[]>([]);
  const [failure, setFailure] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    let active = true;
    api.capabilities(businessId).then((value) => {
      if (!active || !value.enabled.some((ability) => FOOD_ABILITIES.includes(ability))) return;
      setUsesTables(value.enabled.includes("TABLE_SERVICE"));
      Promise.all([api.foodSettings(businessId), api.branches(businessId)]).then(
        ([settings, list]) => {
          if (!active) return;
          setForm(rulesOf(settings));
          setBranches(list);
        },
        (error: unknown) => active && setFailure(errorMessage(error)),
      );
    }, () => undefined);
    return () => {
      active = false;
    };
  }, [businessId]);

  if (!form) return failure ? <FormProblem message={failure} /> : null;

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setSaving(true);
    setSaved(false);
    setFailure(null);
    try {
      setForm(rulesOf(await api.saveFoodSettings(businessId, form)));
      setSaved(true);
    } catch (error) {
      setFailure(errorMessage(error));
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <SettingsBlock title="Comida" note="Cómo trabaja tu local. Elige lo que te sirve; puedes cambiarlo cuando quieras." aside={<SaveStatus saving={saving} saved={saved} />}>
        <form onSubmit={submit} className="space-y-5">
          <Chips
            legend="¿Cuándo se descuentan los insumos?"
            value={form.stockMoment}
            onChange={(stockMoment) => setForm({ ...form, stockMoment })}
            options={[
              { value: "ON_CHARGE", label: "Al cobrar" },
              { value: "ON_KITCHEN", label: "Al mandar a cocina" },
            ]}
          />
          <Chips
            legend="¿Se puede dividir la cuenta?"
            value={form.splitBill ? "YES" : "NO"}
            onChange={(value) => setForm({ ...form, splitBill: value === "YES" })}
            options={[
              { value: "YES", label: "Sí, cada uno paga lo suyo" },
              { value: "NO", label: "No, se cobra completa" },
            ]}
          />
          <Chips
            legend="Al cerrar la caja con cuentas abiertas"
            value={form.openOrdersAtClose}
            onChange={(openOrdersAtClose) => setForm({ ...form, openOrdersAtClose })}
            options={[
              { value: "WARN", label: "Solo avisar" },
              { value: "BLOCK", label: "No dejar cerrar" },
            ]}
          />
          <Chips
            legend="Nombre del cliente en pedidos para llevar"
            value={form.takeawayName}
            onChange={(takeawayName) => setForm({ ...form, takeawayName })}
            options={[
              { value: "NEVER", label: "No pedir" },
              { value: "OPTIONAL", label: "Opcional" },
              { value: "ALWAYS", label: "Siempre" },
            ]}
          />
          <FormProblem message={failure} />
          <button type="submit" disabled={saving} className="h-11 rounded-lg bg-sign px-4 font-semibold text-on-sign hover:bg-sign-pressed disabled:opacity-60">
            Guardar
          </button>
        </form>
      </SettingsBlock>

      {usesTables && branches.map((branch) => <TablesLayout key={branch.id} businessId={businessId} branch={branch} several={branches.length > 1} />)}

      <SettingsBlock title="IGV de restaurantes" note="Las MYPE de restaurantes pagan IGV reducido: 8 % más 2,5 % de IPM en 2026, y 12 % desde 2027.">
        <p className="text-ink-mid">
          Si tu negocio califica, elige la tasa reducida en Facturación, en el régimen. Confírmalo con tu contador antes de cambiarla.
        </p>
      </SettingsBlock>
    </>
  );
}

function TablesLayout({ businessId, branch, several }: { businessId: string; branch: Branch; several: boolean }) {
  const [rows, setRows] = useState<{ id?: string; name: string }[] | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    let active = true;
    api.tables(businessId, branch.id).then(
      (tables) => active && setRows(tables.map((table) => ({ id: table.id, name: table.name }))),
      (error: unknown) => active && setFailure(errorMessage(error)),
    );
    return () => {
      active = false;
    };
  }, [businessId, branch.id]);

  if (!rows) return failure ? <FormProblem message={failure} /> : null;

  const save = async () => {
    setSaving(true);
    setSaved(false);
    setFailure(null);
    try {
      const tables = await api.saveTables(businessId, branch.id, rows.map((row) => ({ id: row.id, name: row.name })));
      setRows(tables.map((table) => ({ id: table.id, name: table.name })));
      setSaved(true);
    } catch (error) {
      setFailure(errorMessage(error));
    } finally {
      setSaving(false);
    }
  };

  return (
    <SettingsBlock title={several ? `Mesas de ${branch.name}` : "Mesas"} note="Ponles el nombre que usan en el local: Mesa 1, Terraza, Barra…" aside={<SaveStatus saving={saving} saved={saved} />}>
      <ul className="space-y-2">
        {rows.map((row, index) => (
          <li key={row.id ?? `new-${index}`} className="flex gap-2">
            <input
              aria-label={`Nombre de la mesa ${index + 1}`}
              className="h-11 min-w-0 flex-1 rounded-lg border border-rule-strong px-3"
              maxLength={30}
              value={row.name}
              onChange={(event) => setRows(rows.map((item, position) => (position === index ? { ...item, name: event.target.value } : item)))}
            />
            <button type="button" aria-label={`Quitar ${row.name}`} className="grid size-11 place-items-center rounded-lg border border-rule-strong"
              onClick={() => setRows(rows.filter((_, position) => position !== index))}>
              <X className="size-4" aria-hidden />
            </button>
          </li>
        ))}
      </ul>
      <div className="mt-3 flex gap-2">
        <button type="button" disabled={rows.length >= 60} onClick={() => setRows([...rows, { name: `Mesa ${rows.length + 1}` }])}
          className="flex h-11 items-center gap-2 rounded-lg border border-rule-strong px-4 font-semibold disabled:opacity-45">
          <Plus className="size-4" aria-hidden />
          Agregar mesa
        </button>
        <button type="button" disabled={saving} onClick={() => void save()} className="h-11 rounded-lg bg-sign px-4 font-semibold text-on-sign disabled:opacity-60">
          Guardar mesas
        </button>
      </div>
      <FormProblem message={failure} />
    </SettingsBlock>
  );
}
