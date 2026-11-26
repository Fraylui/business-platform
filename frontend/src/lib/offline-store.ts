"use client";

import { newDeviceCode, offlineRef } from "@/domain/offline";
import type { SaleInput, SaleItem, SaleSettings, WholesaleSnapshot } from "@/lib/api";

/** What the counter needs to keep selling for one branch, saved the last time it had a connection. */
export interface CounterSnapshot {
  key: string;
  savedAt: string;
  settings: SaleSettings;
  productLines: string[];
  canDiscount: boolean;
  canSellMisc: boolean;
  items: SaleItem[];
  /** Prices by quantity and kinds of customer; null without the WHOLESALE extra, missing in snapshots saved before it. */
  wholesale?: WholesaleSnapshot | null;
}

/** A sale made without internet, waiting on this device until the server takes it. */
export interface QueuedSale {
  ref: string;
  businessId: string;
  personId: string;
  idempotencyKey: string;
  input: SaleInput;
  soldAt: string;
  totalCents: number;
  summary: string;
  failure: string | null;
}

const DATABASE = "counter";
const VERSION = 1;

function open(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DATABASE, VERSION);
    request.onupgradeneeded = () => {
      const database = request.result;
      database.createObjectStore("snapshots", { keyPath: "key" });
      database.createObjectStore("queue", { keyPath: "ref" });
      database.createObjectStore("meta");
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
}

async function run<T>(store: string, mode: IDBTransactionMode, work: (objects: IDBObjectStore) => IDBRequest<T> | void): Promise<T | undefined> {
  const database = await open();
  try {
    return await new Promise<T | undefined>((resolve, reject) => {
      const transaction = database.transaction(store, mode);
      const request = work(transaction.objectStore(store));
      transaction.oncomplete = () => resolve(request ? request.result : undefined);
      transaction.onerror = () => reject(transaction.error);
      transaction.onabort = () => reject(transaction.error);
    });
  } finally {
    database.close();
  }
}

/** Each person keeps their own copy: the branch, prices and permissions they saw are theirs, not whoever came before. */
export function snapshotKey(businessId: string, branchId: string, personId: string): string {
  return `${businessId}|${branchId}|${personId}`;
}

export async function saveSnapshot(snapshot: CounterSnapshot): Promise<void> {
  await run("snapshots", "readwrite", (objects) => objects.put(snapshot));
}

export async function loadSnapshot(key: string): Promise<CounterSnapshot | null> {
  return (await run<CounterSnapshot>("snapshots", "readonly", (objects) => objects.get(key))) ?? null;
}

/** This person's latest snapshot in a business, for opening the counter when the branch list itself cannot load. */
export async function latestSnapshotOf(businessId: string, personId: string): Promise<CounterSnapshot | null> {
  const all = (await run<CounterSnapshot[]>("snapshots", "readonly", (objects) => objects.getAll())) ?? [];
  return (
    all
      .filter((snapshot) => snapshot.key.startsWith(`${businessId}|`) && snapshot.key.endsWith(`|${personId}`))
      .sort((a, b) => b.savedAt.localeCompare(a.savedAt))[0] ?? null
  );
}

export async function listQueue(): Promise<QueuedSale[]> {
  const all = (await run<QueuedSale[]>("queue", "readonly", (objects) => objects.getAll())) ?? [];
  return all.sort((a, b) => a.soldAt.localeCompare(b.soldAt));
}

export async function enqueue(sale: QueuedSale): Promise<void> {
  await run("queue", "readwrite", (objects) => objects.add(sale));
  notify();
}

export async function removeQueued(ref: string): Promise<void> {
  await run("queue", "readwrite", (objects) => objects.delete(ref));
  notify();
}

export async function markFailed(sale: QueuedSale, failure: string): Promise<void> {
  await run("queue", "readwrite", (objects) => objects.put({ ...sale, failure }));
  notify();
}

/** The next ticket reference of this device. The count only grows, so two tickets never share a reference. */
export async function nextRef(): Promise<string> {
  const database = await open();
  try {
    return await new Promise<string>((resolve, reject) => {
      const transaction = database.transaction("meta", "readwrite");
      const meta = transaction.objectStore("meta");
      let ref = "";
      const device = meta.get("device");
      device.onsuccess = () => {
        const code = (device.result as string | undefined) ?? newDeviceCode();
        if (!device.result) meta.put(code, "device");
        const count = meta.get("sequence");
        count.onsuccess = () => {
          const next = ((count.result as number | undefined) ?? 0) + 1;
          meta.put(next, "sequence");
          ref = offlineRef(code, next);
        };
      };
      transaction.oncomplete = () => resolve(ref);
      transaction.onerror = () => reject(transaction.error);
    });
  } finally {
    database.close();
  }
}

/** Asks the browser not to clear the saved sales when space runs low. */
export function keepSalesSafe(): void {
  void navigator.storage?.persist?.().catch(() => undefined);
}

const listeners = new Set<() => void>();

/** Lets every open screen know the queue changed. */
export function onQueueChange(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

function notify() {
  listeners.forEach((listener) => listener());
}
