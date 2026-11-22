"use client";

import { SessionGate } from "@/components/access/session-gate";
import { AgendaScreen } from "@/components/appointments/agenda-screen";

export default function AgendaPage() {
  return <SessionGate>{() => <AgendaScreen />}</SessionGate>;
}
