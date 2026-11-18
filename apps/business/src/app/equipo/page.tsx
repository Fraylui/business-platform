"use client";

import { SessionGate } from "@/components/access/session-gate";
import { TeamScreen } from "@/components/team/team-screen";

export default function TeamPage() {
  return <SessionGate>{(me) => <TeamScreen me={me} />}</SessionGate>;
}
