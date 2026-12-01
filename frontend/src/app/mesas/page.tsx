"use client";

import { SessionGate } from "@/components/access/session-gate";
import { TablesScreen } from "@/components/food/tables-screen";

export default function TablesPage() {
  return <SessionGate>{() => <TablesScreen />}</SessionGate>;
}
