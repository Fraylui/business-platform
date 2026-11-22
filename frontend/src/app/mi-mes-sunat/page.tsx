"use client";

import { SessionGate } from "@/components/access/session-gate";
import { TaxMonthScreen } from "@/components/tax-month/tax-month-screen";

export default function TaxMonthPage() {
  return <SessionGate>{() => <TaxMonthScreen />}</SessionGate>;
}
