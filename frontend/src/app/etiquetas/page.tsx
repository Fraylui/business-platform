"use client";

import { useSearchParams } from "next/navigation";
import { Suspense } from "react";
import { SessionGate } from "@/components/access/session-gate";
import { LabelsScreen } from "@/components/inventory/labels-screen";

function WithProduct() {
  const productId = useSearchParams().get("producto");
  return <SessionGate>{() => <LabelsScreen productId={productId} />}</SessionGate>;
}

export default function LabelsPage() {
  return (
    <Suspense>
      <WithProduct />
    </Suspense>
  );
}
