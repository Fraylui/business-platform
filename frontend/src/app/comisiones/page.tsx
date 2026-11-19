"use client";

import { SessionGate } from "@/components/access/session-gate";
import { CommissionsScreen } from "@/components/commissions/commissions-screen";

export default function CommissionsPage() {
  return <SessionGate>{() => <CommissionsScreen />}</SessionGate>;
}
