"use client";

import { SessionGate } from "@/components/access/session-gate";
import { MarginsScreen } from "@/components/inventory/margins-screen";

export default function MarginsPage() {
  return <SessionGate>{() => <MarginsScreen />}</SessionGate>;
}
