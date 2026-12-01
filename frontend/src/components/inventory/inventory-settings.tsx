"use client";

import { useState, type FormEvent } from "react";
import { api, errorMessage, type BusinessCapability } from "@/lib/api";
import { FormProblem, PrimaryButton, TextField } from "./controls";

const CAPABILITIES: { value: BusinessCapability; label: string; example: string }[] = [
  { value: "EXPIRY_TRACKING", label: "Vencimientos y lotes", example: "Medicinas, lácteos, conservas" },
  { value: "SALE_PRESENTATIONS", label: "Varias presentaciones", example: "Pastilla, blíster y caja" },
  { value: "WEIGHT_AND_MEASURE", label: "Peso y medida", example: "Kilos, litros y metros" },
  { value: "VARIANTS", label: "Tallas y colores", example: "Ropa, calzado, cascos" },
  { value: "SERIAL_NUMBERS", label: "Números de serie e IMEI", example: "Celulares, baterías, equipos" },
  { value: "WARRANTY", label: "Garantía", example: "Repuestos, electrodomésticos" },
  { value: "VEHICLE_COMPATIBILITY", label: "Compatibilidad con vehículos", example: "Repuestos de motos y autos" },
  { value: "PRESCRIPTIONS", label: "Venta con receta", example: "Antibióticos" },
  { value: "SERVICES", label: "Servicios", example: "Cortes, reparaciones, lavado" },
  { value: "MISC_ITEMS", label: "Productos varios", example: "Vender algo que aún no registraste" },
  { value: "CUSTOMER_CREDIT", label: "Fiado", example: "Anotar lo que cada cliente debe y sus abonos" },
  { value: "STAFF_COMMISSIONS", label: "Comisiones", example: "Lo que gana cada persona por lo que atiende" },
  { value: "APPOINTMENTS", label: "Citas y agenda", example: "Agendar clientes con su barbero o técnico y cobrar la cita en un toque" },
  { value: "WORK_ORDERS", label: "Órdenes de trabajo", example: "Recibir motos o equipos, presupuestar y cobrar lo aprobado" },
  { value: "TABLE_SERVICE", label: "Mesas", example: "El mozo toma el pedido en la mesa y se cobra al final" },
  { value: "TAKEAWAY_ORDERS", label: "Para llevar", example: "Pedidos con número del día, como en juguerías y pollerías" },
  { value: "KITCHEN_SCREEN", label: "Cocina en pantalla", example: "Una tablet o TV en cocina que muestra cada pedido al instante" },
  { value: "KITCHEN_TICKET", label: "Comanda impresa", example: "Cada pedido sale impreso para la cocina" },
  { value: "COMBOS", label: "Menú del día", example: "Entrada y segundo a elegir, a un solo precio" },
  { value: "RECIPES", label: "Recetas y costo por plato", example: "Cada plato descuenta sus insumos y sabes cuánto ganas" },
];

interface InventorySettingsProps {
  businessId: string;
  capabilities: BusinessCapability[];
  expiryAlertDays: number;
  onSaved: () => void;
}

/** A business turns on whatever it needs, no matter which category it registered with. */
export function InventorySettings({ businessId, capabilities, expiryAlertDays, onSaved }: InventorySettingsProps) {
  const [enabled, setEnabled] = useState(capabilities);
  const [days, setDays] = useState(String(expiryAlertDays));
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const alertDays = Number(days);
    if (!Number.isInteger(alertDays) || alertDays < 1 || alertDays > 1095) {
      setProblem("Escribe un número de días entre 1 y 1095.");
      return;
    }
    setBusy(true);
    setProblem(null);
    try {
      await Promise.all([api.changeCapabilities(businessId, enabled), api.changeInventorySettings(businessId, alertDays)]);
      onSaved();
    } catch (failure) {
      setProblem(errorMessage(failure));
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} className="space-y-5 p-5" noValidate>
      <fieldset>
        <legend className="font-semibold">Usa solo lo que tu negocio necesita</legend>
        <div className="mt-2 divide-y divide-rule-soft border-y border-rule-soft">
          {CAPABILITIES.map((capability) => (
            <label key={capability.value} className="flex min-h-15 cursor-pointer items-center gap-3 py-2">
              <input
                type="checkbox"
                className="size-5 shrink-0 accent-[var(--sign)]"
                checked={enabled.includes(capability.value)}
                onChange={(event) =>
                  setEnabled((current) => (event.target.checked ? [...current, capability.value] : current.filter((item) => item !== capability.value)))
                }
              />
              <span>
                <span className="block font-semibold">{capability.label}</span>
                <span className="block text-sm text-ink-soft">{capability.example}</span>
              </span>
            </label>
          ))}
        </div>
      </fieldset>
      <TextField
        label="Avísame de los vencimientos con estos días de anticipación"
        value={days}
        onChange={(event) => setDays(event.target.value.replace(/\D/g, "").slice(0, 4))}
        inputMode="numeric"
      />
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        Guardar
      </PrimaryButton>
    </form>
  );
}
