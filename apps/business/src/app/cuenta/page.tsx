"use client";

import { AccountScreen } from "@/components/access/account-screen";
import { SessionGate } from "@/components/access/session-gate";

export default function AccountPage() {
  return <SessionGate>{(me) => <AccountScreen me={me} />}</SessionGate>;
}
