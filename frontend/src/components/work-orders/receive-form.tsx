"use client";

import { useState } from "react";
import { FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { todayInPeru } from "@/domain/inventory";
import { api, errorMessage, newIdempotencyKey, type WorkOrder } from "@/lib/api";

interface ReceiveFormProps {
  businessId: string;
  branchId: string;
  onReceived: (order: WorkOrder) => void;
}

/** What arrives at the counter: who brings it, what it is, the state it is in and what they ask for. */
export function ReceiveForm({ businessId, branchId, onReceived }: ReceiveFormProps) {
  const [form, setForm] = useState({
    firstNames: "",
    paternalSurname: "",
    phone: "",
    description: "",
    plate: "",
    brand: "",
    model: "",
    mileage: "",
    serial: "",
    condition: "",
    accessories: "",
    problem: "",
    promisedOn: "",
  });
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);
  const set = (field: keyof typeof form) => (event: { target: { value: string } }) => setForm({ ...form, [field]: event.target.value });

  return (
    <form
      aria-label="Recibir"
      className="space-y-5 p-4"
      onSubmit={async (event) => {
        event.preventDefault();
        if (!form.firstNames.trim()) return setProblem("Escribe los nombres del cliente.");
        if (!form.description.trim()) return setProblem("Escribe qué se recibe.");
        if (!form.problem.trim()) return setProblem("Escribe qué pide el cliente.");
        if (form.phone.trim() && !/^9\d{8}$/.test(form.phone.trim())) return setProblem("El celular debe tener 9 números y empezar con 9.");
        if (form.mileage.trim() && !/^\d{1,8}$/.test(form.mileage.trim())) return setProblem("Escribe el kilometraje solo con números.");
        setBusy(true);
        setProblem(null);
        try {
          const text = (value: string) => value.trim() || undefined;
          const order = await api.receiveWorkOrder(
            businessId,
            {
              branchId,
              customer: { firstNames: form.firstNames.trim(), paternalSurname: text(form.paternalSurname), phone: text(form.phone) },
              item: {
                description: form.description.trim(),
                plate: text(form.plate),
                brand: text(form.brand),
                model: text(form.model),
                mileage: form.mileage.trim() ? Number(form.mileage.trim()) : undefined,
                serial: text(form.serial),
                condition: text(form.condition),
                accessories: text(form.accessories),
              },
              problem: form.problem.trim(),
              promisedOn: text(form.promisedOn),
            },
            key,
          );
          onReceived(order);
        } catch (failure) {
          setProblem(errorMessage(failure));
        } finally {
          setBusy(false);
        }
      }}
    >
      <fieldset className="space-y-3">
        <legend className="font-semibold">Cliente</legend>
        <div className="grid gap-3 sm:grid-cols-2">
          <TextField label="Nombres" value={form.firstNames} onChange={set("firstNames")} maxLength={80} autoComplete="off" />
          <TextField label="Apellido (opcional)" value={form.paternalSurname} onChange={set("paternalSurname")} maxLength={60} autoComplete="off" />
        </div>
        <TextField label="Celular (opcional)" inputMode="tel" value={form.phone} onChange={set("phone")} maxLength={9} placeholder="987654321" hint="Para avisarle por WhatsApp" />
      </fieldset>

      <fieldset className="space-y-3">
        <legend className="font-semibold">Lo que se recibe</legend>
        <TextField label="¿Qué es?" value={form.description} onChange={set("description")} maxLength={120} placeholder="Moto Honda CB190, celular Samsung A15…" />
        <div className="grid grid-cols-2 gap-3">
          <TextField label="Placa (opcional)" value={form.plate} onChange={set("plate")} maxLength={20} />
          <TextField label="Kilometraje (opcional)" inputMode="numeric" value={form.mileage} onChange={set("mileage")} maxLength={8} />
          <TextField label="Marca (opcional)" value={form.brand} onChange={set("brand")} maxLength={60} />
          <TextField label="Modelo (opcional)" value={form.model} onChange={set("model")} maxLength={60} />
        </div>
        <TextField label="N.° de serie o IMEI (opcional)" value={form.serial} onChange={set("serial")} maxLength={60} />
        <TextField label="Cómo llega (opcional)" value={form.condition} onChange={set("condition")} maxLength={500} placeholder="Rayón en el tanque, pantalla rota…" />
        <TextField label="Deja también (opcional)" value={form.accessories} onChange={set("accessories")} maxLength={300} placeholder="Casco, cargador, funda…" />
      </fieldset>

      <TextField label="¿Qué pide el cliente?" value={form.problem} onChange={set("problem")} maxLength={500} placeholder="Ruido al frenar, cambio de aceite…" />
      <TextField label="Entregar el (opcional)" type="date" value={form.promisedOn} min={todayInPeru()} onChange={set("promisedOn")} />

      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        Recibir
      </PrimaryButton>
    </form>
  );
}
