"use client";

import { SessionGate } from "@/components/access/session-gate";
import { SettingsScreen } from "@/components/settings/settings-screen";

export default function SettingsPage() {
  return <SessionGate>{() => <SettingsScreen />}</SessionGate>;
}
