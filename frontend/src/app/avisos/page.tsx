"use client";

import { SessionGate } from "@/components/access/session-gate";
import { AlertsScreen } from "@/components/alerts/alerts-screen";

export default function AlertsPage() {
  return <SessionGate>{() => <AlertsScreen />}</SessionGate>;
}
