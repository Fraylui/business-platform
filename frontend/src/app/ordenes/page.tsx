"use client";

import { SessionGate } from "@/components/access/session-gate";
import { WorkOrdersScreen } from "@/components/work-orders/work-orders-screen";

export default function WorkOrdersPage() {
  return <SessionGate>{() => <WorkOrdersScreen />}</SessionGate>;
}
