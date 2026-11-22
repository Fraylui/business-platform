"use client";

import { useEffect, useState, type FormEvent } from "react";
import { Chips, FormProblem, controlClass } from "@/components/inventory/controls";
import { SaveStatus, SettingsBlock } from "@/components/ui/settings";
import { WEEKDAYS, clock } from "@/domain/appointments";
import { api, errorMessage } from "@/lib/api";

type Form = { opensAt: string; closesAt: string; closedDays: number[]; slotMinutes: number; services: { productId: string; name: string; minutes: number }[] };

/** When the business takes appointments and how long each service lasts. Shown only with the agenda on. */
export function AppointmentSettingsBlock({ businessId }: { businessId: string }) {
  const [form, setForm] = useState<Form | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    let active = true;
    api.capabilities(businessId).then((value) => {
      if (!active || !value.enabled.includes("APPOINTMENTS")) return;
      api.appointmentSettings(businessId).then(
        (settings) =>
          active &&
          setForm({
            opensAt: clock(settings.opensAt ?? "09:00"),
            closesAt: clock(settings.closesAt ?? "20:00"),
            closedDays: settings.closedDays ?? [],
            slotMinutes: settings.slotMinutes ?? 15,
            services: (settings.services ?? []).flatMap((service) =>
              service.productId && service.name ? [{ productId: service.productId, name: service.name, minutes: service.minutes ?? 30 }] : [],
            ),
          }),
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
      await api.saveAppointmentSettings(businessId, { ...form, opensAt: `${form.opensAt}:00`, closesAt: `${form.closesAt}:00` });
      setSaved(true);
    } catch (error) {
      setFailure(errorMessage(error));
    } finally {
      setSaving(false);
    }
  };
  const toggleDay = (day: number) =>
    setForm({ ...form, closedDays: form.closedDays.includes(day) ? form.closedDays.filter((item) => item !== day) : [...form.closedDays, day] });

  return (
    <SettingsBlock title="Agenda" note="El horario en que se agendan citas y cuánto dura cada servicio." aside={<SaveStatus saving={saving} saved={saved} />}>
      <form onSubmit={submit} className="space-y-5">
        <div className="grid max-w-sm grid-cols-2 gap-3">
          <label className="block text-sm font-semibold">
            Abre
            <input type="time" value={form.opensAt} onChange={(event) => setForm({ ...form, opensAt: event.target.value })} className={`${controlClass} mt-1`} />
          </label>
          <label className="block text-sm font-semibold">
            Cierra
            <input type="time" value={form.closesAt} onChange={(event) => setForm({ ...form, closesAt: event.target.value })} className={`${controlClass} mt-1`} />
          </label>
        </div>
        <fieldset>
          <legend className="text-sm font-semibold">Días que no atiende</legend>
          <div className="mt-1.5 flex flex-wrap gap-2">
            {WEEKDAYS.map((day) => (
              <button
                key={day.value}
                type="button"
                aria-pressed={form.closedDays.includes(day.value)}
                onClick={() => toggleDay(day.value)}
                className={`h-10 min-w-12 rounded-lg border px-2 text-sm font-semibold ${form.closedDays.includes(day.value) ? "border-ink bg-ink text-counter" : "border-rule-strong hover:border-ink"}`}
              >
                {day.label}
              </button>
            ))}
          </div>
        </fieldset>
        <Chips
          legend="Cada turno empieza cada"
          value={String(form.slotMinutes)}
          onChange={(value) => setForm({ ...form, slotMinutes: Number(value) })}
          options={["10", "15", "20", "30", "60"].map((value) => ({ value, label: `${value} min` }))}
        />
        {form.services.length > 0 && (
          <fieldset>
            <legend className="text-sm font-semibold">Duración de cada servicio</legend>
            <ul className="mt-1.5 max-w-md divide-y divide-rule border-y border-rule">
              {form.services.map((service, index) => (
                <li key={service.productId} className="flex items-center justify-between gap-3 py-2 text-[14px]">
                  <span className="min-w-0 truncate">{service.name}</span>
                  <span className="flex items-center gap-2">
                    <input
                      type="number"
                      min={5}
                      max={480}
                      step={5}
                      aria-label={`Minutos de ${service.name}`}
                      value={service.minutes}
                      onChange={(event) =>
                        setForm({ ...form, services: form.services.map((item, position) => (position === index ? { ...item, minutes: Number(event.target.value) } : item)) })
                      }
                      className={`${controlClass} h-10 w-20 text-right`}
                    />
                    min
                  </span>
                </li>
              ))}
            </ul>
          </fieldset>
        )}
        <FormProblem message={failure} />
        <button type="submit" disabled={saving} className="h-11 rounded-lg bg-sign px-4 font-semibold text-on-sign hover:bg-sign-pressed disabled:opacity-60">
          Guardar agenda
        </button>
      </form>
    </SettingsBlock>
  );
}
