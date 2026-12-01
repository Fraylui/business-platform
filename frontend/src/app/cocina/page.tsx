"use client";

import { SessionGate } from "@/components/access/session-gate";
import { KitchenScreen } from "@/components/food/kitchen-screen";

export default function KitchenPage() {
  return <SessionGate>{() => <KitchenScreen />}</SessionGate>;
}
