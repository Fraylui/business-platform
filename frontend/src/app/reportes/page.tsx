"use client";

import { SessionGate } from "@/components/access/session-gate";
import { ReportsScreen } from "@/components/reports/reports-screen";

export default function ReportsPage() {
  return <SessionGate>{() => <ReportsScreen />}</SessionGate>;
}
