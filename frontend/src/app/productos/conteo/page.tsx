"use client";

import { SessionGate } from "@/components/access/session-gate";
import { StockCountScreen } from "@/components/inventory/stock-count-screen";

export default function StockCountPage() {
  return <SessionGate>{() => <StockCountScreen />}</SessionGate>;
}
