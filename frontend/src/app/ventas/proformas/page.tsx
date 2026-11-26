"use client";

import { SessionGate } from "@/components/access/session-gate";
import { QuotesScreen } from "@/components/quotes/quotes-screen";

export default function QuotesPage() {
  return <SessionGate>{() => <QuotesScreen />}</SessionGate>;
}
