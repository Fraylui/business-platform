"use client";

import { CustomFieldsSettings } from "@/components/fields/custom-fields-settings";
import { SaveStatus, SettingsBlock } from "@/components/ui/settings";
import { Loading, Page, PageHeader } from "@/components/ui/page";
import { Check, Download, Monitor, Moon, Sun } from "lucide-react";
import type { CSSProperties } from "react";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { ApiKeysSettings } from "./api-keys-settings";
import { AppointmentSettingsBlock } from "./appointment-settings";
import { FoodSettingsBlock } from "./food-settings";
import { CustomerRequirementsSettings } from "./customer-requirements";
import { InvoicingSettings } from "./invoicing-settings";
import { AutomationRules } from "./automation-rules";
import { WebhooksSettings } from "./webhooks-settings";
import { WholesaleSettings } from "./wholesale-settings";
import { BranchesSettings } from "./branches-settings";
import { applyAccent, applyTheme, readTheme, type ThemeChoice } from "@/components/shell/theme";
import { ACCENT_ORDER, ACCENTS, type BrandAccent } from "@/domain/appearance";
import { api, errorMessage } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";

const THEMES = [
  { value: "light", label: "Claro", icon: Sun },
  { value: "dark", label: "Oscuro", icon: Moon },
  { value: "system", label: "Automático", icon: Monitor },
] as const;

export function SettingsScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Settings key={business.id} businessId={business.id} tradeName={business.tradeName} />}
    </div>
  );
}

function Settings({ businessId, tradeName }: { businessId: string; tradeName: string }) {
  const [accent, setAccent] = useState<BrandAccent | null>(null);
  const [canChange, setCanChange] = useState(false);
  const [owner, setOwner] = useState(false);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [theme, setTheme] = useState<ThemeChoice>(readTheme);

  useEffect(() => {
    let active = true;
    Promise.all([api.appearance(businessId), api.access(businessId)]).then(
      ([appearance, access]) => {
        if (!active) return;
        setAccent(appearance.accent);
        setCanChange(access.owner || "BUSINESS_CONFIGURE" in access.permissions);
        setOwner(access.owner);
      },
      (reason: unknown) => {
        if (active) setProblem(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const choose = async (next: BrandAccent) => {
    if (!canChange || next === accent || saving) return;
    const previous = accent;
    setAccent(next);
    applyAccent(next);
    setSaving(true);
    setSaved(false);
    setProblem(null);
    try {
      await api.changeAppearance(businessId, next);
      setSaved(true);
    } catch (reason) {
      setProblem(errorMessage(reason));
      if (previous) {
        setAccent(previous);
        applyAccent(previous);
      }
    } finally {
      setSaving(false);
    }
  };

  const chooseTheme = (choice: ThemeChoice) => {
    setTheme(choice);
    applyTheme(choice);
  };

  return (
    <Page measure="reading">
      <PageHeader area="Negocio" title="Ajustes" lead={`Cómo se ve y cómo trabaja ${tradeName}: sus colores, sus datos, sus avisos y sus conexiones.`} />
      <div className="mt-6 border-t border-rule" />

      <SettingsBlock
        title="Color del negocio"
        note="Va en el botón de cobrar y en lo que está elegido. Todos se leen bien de día y de noche."
        aside={
          <>
            <SaveStatus saving={saving} saved={saved} />
            {!canChange && accent !== null && <p className="mt-2 text-sm text-ink-soft">Solo quien configura el negocio puede cambiarlo.</p>}
          </>
        }
      >
          {accent === null && !problem ? (
            <Loading shape="block" />
          ) : (
            <div role="radiogroup" aria-label="Color del negocio" className="flex flex-wrap gap-x-2 gap-y-2.5">
              {ACCENT_ORDER.map((code) => {
                const tone = ACCENTS[code];
                const selected = code === accent;
                return (
                  <button
                    key={code}
                    type="button"
                    role="radio"
                    aria-checked={selected}
                    aria-label={tone.label}
                    disabled={!canChange}
                    onClick={() => void choose(code)}
                    style={{ "--swatch": `oklch(0.56 ${tone.chroma} ${tone.hue})` } as CSSProperties}
                    className={`price-tag flex h-10 items-center gap-1.5 bg-[var(--swatch)] py-0 pr-3.5 pl-8 font-mono text-[11.5px] font-medium tracking-[0.06em] text-white uppercase transition-[transform,opacity,filter] duration-150 disabled:cursor-not-allowed ${
                      selected ? "-translate-y-1 [filter:drop-shadow(0_6px_8px_rgb(0_0_0/0.22))]" : "opacity-75 hover:-translate-y-0.5 hover:opacity-100 disabled:hover:translate-y-0"
                    }`}
                  >
                    {selected && <Check className="size-3.5" strokeWidth={2.5} aria-hidden />}
                    {tone.label}
                  </button>
                );
              })}
            </div>
          )}

          <figure className="mt-7 grid items-end gap-4 rounded-xl bg-well p-4 sm:grid-cols-[minmax(0,1fr)_auto] sm:p-5" aria-label="Vista previa">
            <div className="torn-paper paper-shadow max-w-72 px-4 pt-4 pb-5 font-mono text-[12px]">
              <p className="flex justify-between text-[10.5px] tracking-[0.1em] text-paper-ink-soft uppercase">
                <span>{tradeName.slice(0, 18)}</span>
                <span>Venta</span>
              </p>
              <p className="mt-2.5 flex justify-between">
                <span>Arroz 5 kg</span>
                <span className="tabular">24.50</span>
              </p>
              <p className="flex justify-between">
                <span>Leche x 2</span>
                <span className="tabular">9.00</span>
              </p>
              <span className="dashed-rule mt-2.5 block" aria-hidden />
              <p className="mt-2 flex justify-between text-[14px] font-semibold">
                <span>Total</span>
                <span className="tabular">S/ 33.50</span>
              </p>
            </div>
            <div className="flex flex-col items-start gap-2.5 sm:items-end">
              <span className="inline-flex h-8 items-center rounded-md bg-sign-wash px-3 text-sm font-medium text-sign">Yape elegido</span>
              <span className="inline-flex h-12 items-center rounded-xl bg-sign px-5 text-[15px] font-semibold text-on-sign shadow-lift">Cobrar S/ 33.50</span>
            </div>
            <figcaption className="sr-only">Así se ven el ticket y el botón de cobrar con el color elegido.</figcaption>
          </figure>
          <FormProblem message={problem} />
      </SettingsBlock>

      <SettingsBlock title="Tema en este equipo" note="Cada persona elige el suyo. Se recuerda en este celular o computadora.">
        <div role="radiogroup" aria-label="Tema en este equipo" className="grid max-w-md grid-cols-3 gap-2">
          {THEMES.map((option) => {
            const Icon = option.icon;
            const selected = theme === option.value;
            return (
              <button
                key={option.value}
                type="button"
                role="radio"
                aria-checked={selected}
                onClick={() => chooseTheme(option.value)}
                className={`flex h-20 flex-col items-start justify-between rounded-lg border p-3 text-left text-sm transition-colors ${
                  selected ? "border-ink bg-shelf-raised font-medium text-ink" : "border-rule text-ink-mid hover:border-rule-strong hover:text-ink"
                }`}
              >
                <Icon className="size-4" strokeWidth={1.75} aria-hidden />
                {option.label}
              </button>
            );
          })}
        </div>
      </SettingsBlock>

      {canChange && <BranchesSettings businessId={businessId} />}

      {canChange && <AppointmentSettingsBlock businessId={businessId} />}

      {canChange && <FoodSettingsBlock businessId={businessId} />}

      {canChange && <WholesaleSettings businessId={businessId} />}

      {canChange && <InvoicingSettings businessId={businessId} />}

      {canChange && (
        <SettingsBlock title="Datos del cliente" note="Qué pides a tus clientes y cuándo. Decídelo según cómo trabajas; puedes cambiarlo cuando quieras.">
          <CustomerRequirementsSettings businessId={businessId} />
        </SettingsBlock>
      )}

      {canChange && (
        <SettingsBlock title="Datos propios" note="Agrega a tus productos y clientes los datos que el sistema no trae, como la temporada de una prenda o el cumpleaños de un cliente.">
          <CustomFieldsSettings businessId={businessId} />
        </SettingsBlock>
      )}

      {canChange && (
        <SettingsBlock title="Reglas automáticas" note="Que el sistema te avise solo cuando pase algo que te importa. Las reglas solo avisan: nunca cobran, borran ni mueven dinero.">
          <AutomationRules businessId={businessId} />
        </SettingsBlock>
      )}

      {canChange && (
        <SettingsBlock title="Conexiones" note="Avisa a otros sistemas (tu contabilidad, tu tienda en línea) cuando pasa algo en tu negocio. Cada aviso va firmado para que sepan que es tuyo.">
          <WebhooksSettings businessId={businessId} />
        </SettingsBlock>
      )}

      {canChange && (
        <SettingsBlock title="Llaves de la API" note="Para que otro sistema, como el de tu contador, lea tus ventas o tus productos sin usar tu contraseña. Puedes revocarlas cuando quieras.">
          <ApiKeysSettings businessId={businessId} />
        </SettingsBlock>
      )}

      {owner && (
        <SettingsBlock title="Tus datos" note="Todo lo que registraste es tuyo. Descárgalo cuando quieras: para guardarlo, para tu contador o para llevarlo a otro sistema.">
          <a
            href={api.exportUrl(businessId)}
            download
            className="inline-flex h-11 w-fit items-center gap-2 rounded-xl border border-rule-strong px-4 font-semibold transition-colors hover:border-ink"
          >
            <Download className="size-4" aria-hidden />
            Descargar todos mis datos
          </a>
          <p className="mt-2 text-sm text-ink-soft">Un archivo .zip con productos, stock, ventas, clientes, proveedores, compras y movimientos, para abrir en Excel.</p>
        </SettingsBlock>
      )}
    </Page>
  );
}
