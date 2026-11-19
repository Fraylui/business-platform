"use client";

import { SessionGate } from "@/components/access/session-gate";
import { PurchasesScreen } from "@/components/purchases/purchases-screen";

export default function PurchasesPage() {
  return <SessionGate>{() => <PurchasesScreen />}</SessionGate>;
}
