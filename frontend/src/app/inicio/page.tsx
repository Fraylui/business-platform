"use client";

import { SessionGate } from "@/components/access/session-gate";
import { HomeScreen } from "@/components/home/home-screen";

export default function HomePage() {
  return <SessionGate>{(me) => <HomeScreen me={me} />}</SessionGate>;
}
