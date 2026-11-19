"use client";

import { SessionGate } from "@/components/access/session-gate";
import { CashScreen } from "@/components/cash/cash-screen";

export default function CashPage() {
  return <SessionGate>{() => <CashScreen />}</SessionGate>;
}
