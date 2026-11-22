"use client";

import { MessageCircle, Plus, X } from "lucide-react";
import { useCallback, useEffect, useState, type ReactNode } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { useCustomerSearch } from "@/components/customers/use-customer-search";
import { Chips, FormProblem, TextField } from "@/components/inventory/controls";
import { BranchPicker, DayStepper, Loading, Page, PageHeader, Toolbar, Unavailable } from "@/components/ui/page";
import { STATUS_LABELS, clock, dayLabel, hourMarks, placement, reminderText, type Status } from "@/domain/appointments";
import { whatsappLink } from "@/domain/customers";
import { todayInPeru } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import { api, ApiError, errorMessage, type AgendaDay, type AppointmentSettings, type AppointmentView, type PaymentMethod } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { useBranchPlace } from "@/state/branch-place";

export function AgendaScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Agenda key={business.id} businessId={business.id} businessName={business.tradeName} />}
    </div>
  );
}

type Panel = { kind: "new" } | { kind: "detail"; id: string } | null;

function Agenda({ businessId, businessName }: { businessId: string; businessName: string }) {
  const { place, branchId, setBranchId, failure: placeFailure } = useBranchPlace(businessId);
  const today = todayInPeru();
  const [day, setDay] = useState(today);
  const [agenda, setAgenda] = useState<{ key: string; value: AgendaDay } | null>(null);
  const [problem, setProblem] = useState<{ code: string | null; message: string } | null>(null);
  const [panel, setPanel] = useState<Panel>(null);
  const [round, setRound] = useState(0);
  const key = `${branchId}|${day}|${round}`;

  useEffect(() => {
    if (!branchId) return;
    let active = true;
    api.agenda(businessId, branchId, day).then(
      (value) => {
        if (!active) return;
        setProblem(null);
        setAgenda({ key, value });
      },
      (error: unknown) => active && setProblem({ code: error instanceof ApiError ? error.code : null, message: errorMessage(error) }),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, day, key]);

  const refresh = useCallback(() => setRound((value) => value + 1), []);

  if (problem?.code === "APPOINTMENTS_NOT_ENABLED") {
    return <Unavailable title="La agenda está apagada" detail="Actívala en Ajustes, en las funciones del negocio, para agendar citas." />;
  }
  if (placeFailure) return <Page><FormProblem message={placeFailure} /></Page>;
  if (!place || !branchId) return <Page><Loading /></Page>;
  const shown = agenda?.key === key ? agenda.value : null;
  const selected = panel?.kind === "detail" ? shown?.appointments.find((item) => item.id === panel.id) : undefined;

  return (
    <Page>
      <PageHeader area="Operación" title="Agenda" lead={dayLabel(day)}>
        <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />
      </PageHeader>
      <Toolbar className="flex flex-wrap items-center gap-2">
        <DayStepper day={day} today={today} onChange={setDay} future />
        <button
          type="button"
          onClick={() => setPanel({ kind: "new" })}
          className="ml-auto inline-flex h-9 items-center gap-2 rounded-lg bg-sign px-3 text-sm font-semibold text-on-sign hover:bg-sign-pressed"
        >
          <Plus className="size-4" aria-hidden />
          Nueva cita
        </button>
      </Toolbar>

      {problem && <div className="mt-6"><FormProblem message={problem.message} /></div>}
      {!shown ? <Loading /> : <Day agenda={shown} onOpen={(id) => setPanel({ kind: "detail", id })} />}

      {panel && (
        <Drawer title={panel.kind === "new" ? "Nueva cita" : "Cita"} onClose={() => setPanel(null)}>
          {panel.kind === "new" ? (
            <NewAppointment
              businessId={businessId}
              branchId={branchId}
              day={day}
              professionals={shown?.professionals ?? []}
              onBooked={(view) => {
                // The agenda moves to the booked day, so the new appointment is in view.
                setDay(view.startsAt.split("T")[0]);
                refresh();
                setPanel({ kind: "detail", id: view.id });
              }}
            />
          ) : selected ? (
            <Detail key={`${selected.id}-${selected.version}`} businessId={businessId} businessName={businessName} appointment={selected} onChanged={refresh} />
          ) : (
            <Loading shape="block" />
          )}
        </Drawer>
      )}
    </Page>
  );
}

function Day({ agenda, onOpen }: { agenda: AgendaDay; onOpen: (id: string) => void }) {
  if (!agenda.open) return <p className="mt-8 text-ink-soft">Este día el negocio no atiende.</p>;
  const columns = [
    ...agenda.professionals.map((person) => ({ id: person.personId as string | null, name: person.name })),
    ...(agenda.appointments.some((item) => !item.staffId) ? [{ id: null, name: "Sin asignar" }] : []),
  ];
  const marks = hourMarks(agenda.opensAt, agenda.closesAt);
  const visible = agenda.appointments.filter((item) => item.status !== "CANCELLED");
  return (
    <>
      {/* Computer: one column per professional along the day. */}
      <div className="mt-6 hidden overflow-x-auto pb-6 lg:block">
        <div className="grid min-w-full" style={{ gridTemplateColumns: `3.5rem repeat(${columns.length}, minmax(10rem, 1fr))` }}>
          <div />
          {columns.map((column) => (
            <p key={column.id ?? "none"} className="truncate border-b border-rule px-2 pb-2 text-sm font-semibold">{column.name}</p>
          ))}
          <div className="relative" style={{ height: `${marks.length * 4.5}rem` }}>
            {marks.map((mark) => (
              <span key={mark} className="absolute -translate-y-1/2 font-mono text-[11px] text-ink-faint" style={{ top: `${placement(`${mark}:00`, `${mark}:00`, agenda.opensAt, agenda.closesAt).top}%` }}>
                {mark}
              </span>
            ))}
          </div>
          {columns.map((column) => (
            <div key={column.id ?? "none"} className="relative border-l border-rule" style={{ height: `${marks.length * 4.5}rem` }}>
              {visible
                .filter((item) => (item.staffId ?? null) === column.id)
                .map((item) => {
                  const spot = placement(item.startsAt, item.endsAt, agenda.opensAt, agenda.closesAt);
                  return (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => onOpen(item.id)}
                      className={`absolute inset-x-1 overflow-hidden rounded-md border px-2 py-1 text-left text-[12px] leading-tight ${tone(item.status as Status)}`}
                      style={{ top: `${spot.top}%`, height: `${Math.max(spot.height, 3)}%` }}
                    >
                      <span className="block font-semibold">{clock(item.startsAt)} · {item.customerName}</span>
                      <span className="block truncate text-ink-mid">{item.services.map((service) => service.name).join(", ")}</span>
                    </button>
                  );
                })}
            </div>
          ))}
        </div>
      </div>

      {/* Phone: each professional's list in order. */}
      <div className="mt-6 space-y-8 lg:hidden">
        {columns.map((column) => {
          const items = visible.filter((item) => (item.staffId ?? null) === column.id);
          return (
            <section key={column.id ?? "none"} aria-label={column.name}>
              <h2 className="font-display text-[15px] font-semibold">{column.name}</h2>
              {items.length === 0 ? (
                <p className="mt-1 text-[13px] text-ink-soft">Sin citas.</p>
              ) : (
                <ul className="mt-2 space-y-2">
                  {items.map((item) => (
                    <li key={item.id}>
                      <button type="button" onClick={() => onOpen(item.id)} className={`flex w-full items-start gap-3 rounded-lg border px-3 py-2.5 text-left ${tone(item.status as Status)}`}>
                        <span className="font-mono text-sm font-semibold">{clock(item.startsAt)}</span>
                        <span className="min-w-0">
                          <span className="block font-medium">{item.customerName}</span>
                          <span className="block truncate text-[13px] text-ink-mid">{item.services.map((service) => service.name).join(", ")}</span>
                        </span>
                        <span className="ml-auto text-[12px] text-ink-soft">{STATUS_LABELS[item.status as Status]}</span>
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          );
        })}
        {columns.length === 0 && <p className="text-ink-soft">Agrega a tu equipo para agendar con cada profesional.</p>}
      </div>
    </>
  );
}

function tone(status: Status): string {
  switch (status) {
    case "ARRIVED":
      return "border-sign bg-shelf-raised";
    case "CHARGED":
      return "border-rule bg-well text-ink-mid";
    case "NO_SHOW":
      return "border-danger/50 bg-shelf-raised text-ink-mid line-through";
    default:
      return "border-rule-strong bg-shelf-raised hover:border-ink";
  }
}

function Drawer({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => event.key === "Escape" && onClose();
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);
  return (
    <div className="fixed inset-0 z-40 flex justify-end">
      <button type="button" aria-label="Cerrar" onClick={onClose} className="absolute inset-0 bg-ink/20" />
      <aside role="dialog" aria-label={title} className="relative flex h-full w-full flex-col overflow-y-auto bg-counter shadow-xl sm:w-[26rem]">
        <header className="sticky top-0 z-10 flex items-center justify-between border-b border-rule bg-counter px-5 py-3">
          <h2 className="font-display text-lg font-semibold">{title}</h2>
          <button type="button" aria-label="Cerrar" onClick={onClose} className="grid size-9 place-items-center rounded-md hover:bg-well">
            <X className="size-4" aria-hidden />
          </button>
        </header>
        <div className="space-y-6 px-5 py-5">{children}</div>
      </aside>
    </div>
  );
}

function NewAppointment({ businessId, branchId, day, professionals, onBooked }: {
  businessId: string;
  branchId: string;
  day: string;
  professionals: AgendaDay["professionals"];
  onBooked: (view: AppointmentView) => void;
}) {
  const [settings, setSettings] = useState<{ services: Service[] } | null>(null);
  const [name, setName] = useState("");
  const [phone, setPhone] = useState("");
  const [customerId, setCustomerId] = useState<string | null>(null);
  const [serviceIds, setServiceIds] = useState<string[]>([]);
  const [staffId, setStaffId] = useState<string>(professionals[0]?.personId ?? "ANY");
  const [date, setDate] = useState(day);
  const [time, setTime] = useState<string | null>(null);
  const [slots, setSlots] = useState<{ key: string; list: string[] } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [requestKey, setRequestKey] = useState(() => crypto.randomUUID());
  const search = useCustomerSearch(businessId, customerId ? "" : name.trim().length >= 2 ? name.trim() : "");
  const slotKey = `${date}|${staffId}|${serviceIds.join(",")}`;

  useEffect(() => {
    let active = true;
    api.appointmentSettings(businessId).then(
      (value) => active && setSettings({ services: servicesOf(value) }),
      (error: unknown) => active && setFailure(errorMessage(error)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  useEffect(() => {
    if (serviceIds.length === 0) return;
    let active = true;
    api.freeSlots(businessId, branchId, date, staffId === "ANY" ? null : staffId, serviceIds).then(
      (list) => active && setSlots({ key: slotKey, list }),
      (error: unknown) => active && setFailure(errorMessage(error)),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, date, staffId, serviceIds, slotKey]);

  if (!settings) return failure ? <FormProblem message={failure} /> : <Loading shape="block" />;
  const free = slots?.key === slotKey ? slots.list : null;
  const toggle = (id: string) => {
    setTime(null);
    setServiceIds((list) => (list.includes(id) ? list.filter((item) => item !== id) : [...list, id]));
  };
  const minutes = settings.services.filter((service) => serviceIds.includes(service.productId)).reduce((sum, service) => sum + service.minutes, 0);

  const submit = async () => {
    if (!time || busy) return;
    setBusy(true);
    setFailure(null);
    try {
      const view = await api.bookAppointment(
        businessId,
        branchId,
        {
          customerId: customerId ?? undefined,
          customerName: name.trim(),
          customerPhone: phone.trim() || undefined,
          staffId: staffId === "ANY" ? undefined : staffId,
          startsAt: `${date}T${time.slice(0, 5)}:00`,
          serviceIds,
        },
        requestKey,
      );
      setRequestKey(crypto.randomUUID());
      onBooked(view);
    } catch (error) {
      setFailure(errorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <div className="space-y-3">
        <TextField label="Cliente" value={name} autoComplete="off" onChange={(event) => { setName(event.target.value); setCustomerId(null); }} placeholder="Nombre o búscalo en tu lista" />
        {!customerId && search.items && search.items.length > 0 && (
          <ul className="divide-y divide-rule rounded-lg border border-rule text-[14px]">
            {search.items.slice(0, 4).map((customer) => (
              <li key={customer.id}>
                <button
                  type="button"
                  onClick={() => {
                    setCustomerId(customer.id);
                    setName(customer.displayName);
                    setPhone(customer.phone ?? "");
                  }}
                  className="w-full px-3 py-2 text-left hover:bg-well"
                >
                  {customer.displayName} {customer.phone && <span className="text-ink-soft">· {customer.phone}</span>}
                </button>
              </li>
            ))}
          </ul>
        )}
        <TextField label="Celular" inputMode="numeric" maxLength={9} value={phone} onChange={(event) => setPhone(event.target.value.replace(/\D/g, ""))} hint="Para enviarle el recordatorio por WhatsApp." />
      </div>

      <fieldset>
        <legend className="text-sm font-semibold">Servicios</legend>
        {settings.services.length === 0 ? (
          <p className="mt-1 text-[13px] text-ink-soft">Primero crea tus servicios en Productos.</p>
        ) : (
          <div className="mt-1.5 flex flex-wrap gap-2">
            {settings.services.map((service) => (
              <button
                key={service.productId}
                type="button"
                aria-pressed={serviceIds.includes(service.productId)}
                onClick={() => toggle(service.productId)}
                className={`min-h-11 rounded-lg border px-3 text-[0.9375rem] font-semibold ${serviceIds.includes(service.productId) ? "border-ink bg-ink text-counter" : "border-rule-strong hover:border-ink"}`}
              >
                {service.name} <span className="font-normal opacity-70">{service.minutes} min</span>
              </button>
            ))}
          </div>
        )}
      </fieldset>

      <Chips
        legend="Con quién"
        value={staffId}
        onChange={(value) => { setStaffId(value); setTime(null); }}
        options={[...professionals.map((person) => ({ value: person.personId, label: person.name.split(" ")[0] })), { value: "ANY", label: "Cualquiera" }]}
      />

      <div>
        <TextField label="Día" type="date" min={todayInPeru()} value={date} onChange={(event) => { setDate(event.target.value); setTime(null); }} />
        <p className="mt-3 text-sm font-semibold">Hora {minutes > 0 && <span className="font-normal text-ink-soft">· dura {minutes} min</span>}</p>
        {serviceIds.length === 0 ? (
          <p className="mt-1 text-[13px] text-ink-soft">Elige los servicios para ver las horas libres.</p>
        ) : !free ? (
          <Loading shape="block" />
        ) : free.length === 0 ? (
          <p className="mt-1 text-[13px] text-ink-soft">No hay horas libres ese día. Prueba otro día u otra persona.</p>
        ) : (
          <div className="mt-1.5 grid grid-cols-4 gap-2" role="radiogroup" aria-label="Hora">
            {free.map((slot) => (
              <button
                key={slot}
                type="button"
                role="radio"
                aria-checked={time === slot}
                onClick={() => setTime(slot)}
                className={`h-10 rounded-lg border font-mono text-sm ${time === slot ? "border-ink bg-ink text-counter" : "border-rule-strong hover:border-ink"}`}
              >
                {clock(slot)}
              </button>
            ))}
          </div>
        )}
      </div>

      <FormProblem message={failure} />
      <button
        type="button"
        disabled={!time || !name.trim() || busy}
        onClick={() => void submit()}
        className="h-12 w-full rounded-xl bg-sign font-display font-semibold text-on-sign hover:bg-sign-pressed disabled:opacity-50"
      >
        {busy ? "Agendando…" : time ? `Agendar a las ${clock(time)}` : "Agendar"}
      </button>
    </>
  );
}

type Service = { productId: string; name: string; minutes: number };

/** The settings type also serves as a request body, so its fields arrive optional. */
function servicesOf(settings: AppointmentSettings): Service[] {
  return (settings.services ?? []).flatMap((service) =>
    service.productId && service.name ? [{ productId: service.productId, name: service.name, minutes: service.minutes ?? 30 }] : [],
  );
}

const METHODS: { value: PaymentMethod; label: string }[] = [
  { value: "CASH", label: "Efectivo" },
  { value: "YAPE", label: "Yape" },
  { value: "PLIN", label: "Plin" },
  { value: "CARD", label: "Tarjeta" },
  { value: "TRANSFER", label: "Transferencia" },
];

function Detail({ businessId, businessName, appointment, onChanged }: { businessId: string; businessName: string; appointment: AppointmentView; onChanged: () => void }) {
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [method, setMethod] = useState<PaymentMethod>("CASH");
  const [seen, setSeen] = useState(false);
  const [chargeKey] = useState(() => crypto.randomUUID());
  const status = appointment.status as Status;
  const open = status === "BOOKED" || status === "ARRIVED";
  const wallet = method === "YAPE" || method === "PLIN";

  const act = async (work: () => Promise<AppointmentView>) => {
    setBusy(true);
    setFailure(null);
    try {
      await work();
      onChanged();
    } catch (error) {
      setFailure(errorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <div>
        <p className="font-mono text-sm text-ink-soft">
          {dayLabel(appointment.startsAt.split("T")[0])} · {clock(appointment.startsAt)} a {clock(appointment.endsAt)}
        </p>
        <p className="mt-1 font-display text-xl font-semibold">{appointment.customerName}</p>
        <p className="text-[14px] text-ink-mid">
          {appointment.staffName ?? "Sin asignar"} · {STATUS_LABELS[status]}
          {appointment.statusNote ? ` · ${appointment.statusNote}` : ""}
        </p>
        {appointment.earlierNoShows > 0 && (
          <p className="mt-2 rounded-lg bg-warn-wash px-3 py-2 text-[13px]">
            Faltó {appointment.earlierNoShows === 1 ? "una vez" : `${appointment.earlierNoShows} veces`} antes.
          </p>
        )}
      </div>

      <ul className="divide-y divide-rule border-y border-rule text-[14px]">
        {appointment.services.map((service) => (
          <li key={service.productId} className="flex justify-between py-2">
            <span>{service.name} <span className="text-ink-soft">· {service.minutes} min</span></span>
            <span className="tabular-nums">{formatMoney(service.priceCents)}</span>
          </li>
        ))}
        <li className="flex justify-between py-2 font-semibold">
          <span>Total</span>
          <span className="tabular-nums">{formatMoney(appointment.totalCents)}</span>
        </li>
      </ul>

      {appointment.customerPhone && open && (
        <a
          href={whatsappLink(appointment.customerPhone, reminderText(appointment, businessName))}
          target="_blank"
          rel="noreferrer"
          className="inline-flex h-10 items-center gap-2 rounded-lg border border-rule-strong px-3 text-sm font-semibold hover:border-ink"
        >
          <MessageCircle className="size-4" aria-hidden />
          Recordar por WhatsApp
        </a>
      )}

      {status === "CHARGED" && <p className="rounded-lg bg-well px-3 py-2 text-sm font-medium">Cobrada en la venta {appointment.saleCode}.</p>}

      {open && (
        <section aria-label="Cobrar" className="space-y-3 rounded-xl border border-rule p-4">
          <Chips legend="Cobrar con" value={method} onChange={(value) => { setMethod(value); setSeen(false); }} options={METHODS} />
          {wallet && (
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={seen} onChange={(event) => setSeen(event.target.checked)} className="size-4" />
              Ya vi el pago en el celular
            </label>
          )}
          <button
            type="button"
            disabled={busy}
            onClick={() => void act(() => api.chargeAppointment(businessId, appointment.id, { method, walletConfirmed: wallet ? seen : undefined }, chargeKey))}
            className="h-12 w-full rounded-xl bg-sign font-display font-semibold text-on-sign hover:bg-sign-pressed disabled:opacity-50"
          >
            Cobrar {formatMoney(appointment.totalCents)}
          </button>
        </section>
      )}

      {open && (
        <div className="flex flex-wrap gap-2">
          {status === "BOOKED" && (
            <SmallButton disabled={busy} onClick={() => void act(() => api.appointmentStatus(businessId, appointment.id, "ARRIVED"))}>Llegó</SmallButton>
          )}
          {status === "BOOKED" && (
            <SmallButton disabled={busy} onClick={() => void act(() => api.appointmentStatus(businessId, appointment.id, "NO_SHOW"))}>No vino</SmallButton>
          )}
          <SmallButton danger disabled={busy} onClick={() => void act(() => api.appointmentStatus(businessId, appointment.id, "CANCELLED"))}>Cancelar cita</SmallButton>
        </div>
      )}
      <FormProblem message={failure} />
    </>
  );
}

function SmallButton({ children, onClick, disabled, danger }: { children: ReactNode; onClick: () => void; disabled?: boolean; danger?: boolean }) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      className={`h-10 rounded-lg border px-3 text-sm font-semibold disabled:opacity-50 ${danger ? "border-danger/60 text-danger hover:border-danger" : "border-rule-strong hover:border-ink"}`}
    >
      {children}
    </button>
  );
}

