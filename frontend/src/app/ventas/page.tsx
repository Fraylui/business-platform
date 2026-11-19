"use client";

import { SessionGate } from "@/components/access/session-gate";
import { SalesDayScreen } from "@/components/sale/sales-day-screen";

export default function SalesDayPage() {
  return <SessionGate>{() => <SalesDayScreen />}</SessionGate>;
}
