"use client";

import { AccessBar, SessionGate } from "@/components/access/session-gate";
import { CounterApp } from "@/components/counter-app";

export default function Page() {
  return (
    <SessionGate>
      {(me) => (
        <>
          <AccessBar me={me} />
          <CounterApp />
        </>
      )}
    </SessionGate>
  );
}
