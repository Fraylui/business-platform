"use client";

import { SessionGate } from "@/components/access/session-gate";
import { TransfersScreen } from "@/components/transfers/transfers-screen";

export default function TransfersPage() {
  return <SessionGate>{() => <TransfersScreen />}</SessionGate>;
}
