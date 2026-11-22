"use client";

import { useSearchParams } from "next/navigation";
import { Suspense } from "react";
import { SessionGate } from "@/components/access/session-gate";
import { PanelScreen } from "@/components/backoffice/panel-screen";

function WithBusiness() {
  const businessId = useSearchParams().get("negocio");
  return <SessionGate>{() => <PanelScreen businessId={businessId} />}</SessionGate>;
}

export default function PanelPage() {
  return (
    <Suspense>
      <WithBusiness />
    </Suspense>
  );
}
