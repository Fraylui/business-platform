"use client";

import { SessionGate } from "@/components/access/session-gate";
import { CustomersScreen } from "@/components/customers/customers-screen";

export default function CustomersPage() {
  return <SessionGate>{() => <CustomersScreen />}</SessionGate>;
}
