"use client";

import { SessionGate } from "@/components/access/session-gate";
import { ProductsScreen } from "@/components/inventory/products-screen";

export default function ProductsPage() {
  return <SessionGate>{() => <ProductsScreen />}</SessionGate>;
}
