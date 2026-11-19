"use client";

import { SessionGate } from "@/components/access/session-gate";
import { LayawaysScreen } from "@/components/layaways/layaways-screen";

export default function LayawaysPage() {
  return <SessionGate>{() => <LayawaysScreen />}</SessionGate>;
}
