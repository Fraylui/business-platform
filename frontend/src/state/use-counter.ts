"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import type { SampleBusiness } from "@/data/businesses";
import {
  addToSale,
  changeQuantity,
  commitSale,
  type CatalogItem,
  type CommitResult,
  type CompletedSale,
  type Customer,
  type Inventory,
  type Payment,
  type SaleLine,
  type SaleRejection,
  type Selection,
} from "@/domain/sale";

interface Snapshot {
  inventory: Inventory;
  customers: Customer[];
  sales: CompletedSale[];
}

const storageKey = (businessId: string) => `sales-counter:v1:${businessId}`;

function initialSnapshot(business: SampleBusiness): Snapshot {
  return { inventory: business.inventory, customers: business.customers, sales: [] };
}

function readSnapshot(business: SampleBusiness): Snapshot {
  try {
    const stored = window.localStorage.getItem(storageKey(business.id));
    return stored ? (JSON.parse(stored) as Snapshot) : initialSnapshot(business);
  } catch {
    return initialSnapshot(business);
  }
}

/** Identifier that also works on plain http, where crypto.randomUUID is missing. */
function createId(): string {
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;
}

export function useCounter(business: SampleBusiness) {
  const [snapshot, setSnapshot] = useState<Snapshot>(() => readSnapshot(business));
  const [lines, setLines] = useState<SaleLine[]>([]);

  useEffect(() => {
    try {
      window.localStorage.setItem(storageKey(business.id), JSON.stringify(snapshot));
    } catch {
      // The demo keeps working in memory when storage is blocked.
    }
  }, [business.id, snapshot]);

  const add = useCallback(
    (item: CatalogItem, selection: Selection): SaleRejection | null => {
      const result = addToSale(lines, item, selection, snapshot.inventory, business.catalog);
      if (!result.ok) return result.reason;
      setLines(result.lines);
      return null;
    },
    [business.catalog, lines, snapshot.inventory],
  );

  const change = useCallback(
    (lineId: string, delta: number): SaleRejection | null => {
      const result = changeQuantity(lines, lineId, delta, snapshot.inventory, business.catalog);
      if (!result.ok) return result.reason;
      setLines(result.lines);
      return null;
    },
    [business.catalog, lines, snapshot.inventory],
  );

  const checkout = useCallback(
    (payment: Payment): CommitResult => {
      const result = commitSale({
        lines,
        inventory: snapshot.inventory,
        catalog: business.catalog,
        customers: snapshot.customers,
        payment,
        saleId: createId(),
        soldAt: new Date().toISOString(),
      });
      if (result.ok) {
        setSnapshot({
          inventory: result.inventory,
          customers: result.customers,
          sales: [result.sale, ...snapshot.sales],
        });
        setLines([]);
      }
      return result;
    },
    [business.catalog, lines, snapshot],
  );

  const reset = useCallback(() => {
    setSnapshot(initialSnapshot(business));
    setLines([]);
  }, [business]);

  const clear = useCallback(() => setLines([]), []);

  return useMemo(
    () => ({ ...snapshot, lines, add, change, checkout, clear, reset }),
    [snapshot, lines, add, change, checkout, clear, reset],
  );
}

export type Counter = ReturnType<typeof useCounter>;

export interface Trial {
  id: string;
  businessName: string;
  seconds: number;
  taps: number;
  method: Payment["method"];
  finishedAt: string;
}

const TRIALS_KEY = "sales-counter:v1:trials";

export function readTrials(): Trial[] {
  try {
    return JSON.parse(window.localStorage.getItem(TRIALS_KEY) ?? "[]") as Trial[];
  } catch {
    return [];
  }
}

export function saveTrial(trial: Omit<Trial, "id">): Trial[] {
  const next = [{ ...trial, id: createId() }, ...readTrials()];
  try {
    window.localStorage.setItem(TRIALS_KEY, JSON.stringify(next));
  } catch {
    // Results stay visible for this session only.
  }
  return next;
}

export function clearTrials(): void {
  try {
    window.localStorage.removeItem(TRIALS_KEY);
  } catch {
    // Nothing to clear when storage is blocked.
  }
}
