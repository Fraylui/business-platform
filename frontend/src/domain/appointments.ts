/** Words and arithmetic for the agenda. Times arrive as Lima local times, "2026-11-23T10:00:00". */

export type Status = "BOOKED" | "ARRIVED" | "CHARGED" | "NO_SHOW" | "CANCELLED";

export const STATUS_LABELS: Record<Status, string> = {
  BOOKED: "Agendada",
  ARRIVED: "Llegó",
  CHARGED: "Cobrada",
  NO_SHOW: "No vino",
  CANCELLED: "Cancelada",
};

export const WEEKDAYS = [
  { value: 1, label: "Lun" },
  { value: 2, label: "Mar" },
  { value: 3, label: "Mié" },
  { value: 4, label: "Jue" },
  { value: 5, label: "Vie" },
  { value: 6, label: "Sáb" },
  { value: 7, label: "Dom" },
];

/** "10:00:00" or "2026-11-23T10:00:00" → "10:00". */
export function clock(time: string): string {
  const part = time.includes("T") ? time.split("T")[1] : time;
  return part.slice(0, 5);
}

export function minutesOf(time: string): number {
  const [hours, minutes] = clock(time).split(":").map(Number);
  return hours * 60 + minutes;
}

/** Where a block sits in a day column, as percentages of the open hours. */
export function placement(startsAt: string, endsAt: string, opensAt: string, closesAt: string): { top: number; height: number } {
  const open = minutesOf(opensAt);
  const span = Math.max(1, minutesOf(closesAt) - open);
  const start = Math.max(0, minutesOf(startsAt) - open);
  const end = Math.min(span, minutesOf(endsAt) - open);
  return { top: (start / span) * 100, height: (Math.max(end - start, 0) / span) * 100 };
}

/** The hours to mark down the side of the agenda, on the hour. */
export function hourMarks(opensAt: string, closesAt: string): string[] {
  const marks: string[] = [];
  for (let minutes = Math.ceil(minutesOf(opensAt) / 60) * 60; minutes <= minutesOf(closesAt); minutes += 60) {
    marks.push(`${String(minutes / 60).padStart(2, "0")}:00`);
  }
  return marks;
}

const dayName = new Intl.DateTimeFormat("es-PE", { weekday: "long", day: "numeric", month: "long", timeZone: "UTC" });

export function dayLabel(day: string): string {
  const [year, month, date] = day.split("-").map(Number);
  const text = dayName.format(new Date(Date.UTC(year, month - 1, date)));
  return text.charAt(0).toUpperCase() + text.slice(1);
}

export function shiftDay(day: string, days: number): string {
  const [year, month, date] = day.split("-").map(Number);
  return new Date(Date.UTC(year, month - 1, date + days)).toISOString().slice(0, 10);
}

/** The WhatsApp reminder, ready to send. */
export function reminderText(appointment: { customerName: string; startsAt: string; staffName?: string | null; services: { name: string }[] }, businessName: string): string {
  const [day] = appointment.startsAt.split("T");
  const first = appointment.customerName.split(" ")[0];
  const what = appointment.services.map((service) => service.name.toLowerCase()).join(" y ");
  const with_ = appointment.staffName ? ` con ${appointment.staffName.split(" ")[0]}` : "";
  return `Hola ${first}, te recordamos tu cita en ${businessName} el ${dayLabel(day).toLowerCase()} a las ${clock(appointment.startsAt)}${with_} para ${what}. Si no puedes venir, avísanos por aquí. ¡Te esperamos!`;
}
