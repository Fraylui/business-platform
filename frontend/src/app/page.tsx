"use client";

import { AccessBar, SessionGate } from "@/components/access/session-gate";
import { CounterScreen } from "@/components/sale/counter-screen";

export default function Page() {
  return (
    <SessionGate>
      {(me) => (
        <>
          <AccessBar />
          <CounterScreen me={me} />
        </>
      )}
    </SessionGate>
  );
}
