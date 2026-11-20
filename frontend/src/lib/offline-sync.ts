"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { isUnreachable, queueSummary, type QueuedSummary } from "@/domain/offline";
import { api, errorMessage } from "@/lib/api";
import { listQueue, markFailed, onQueueChange, removeQueued, type QueuedSale } from "@/lib/offline-store";

const RETRY_MS = 30_000;

/** One round per person at a time, so one person's round never stands in for another's. */
const rounds = new Map<string, Promise<void>>();

/**
 * Sends the sales kept on this device, oldest first, each with the key it was made with so a retry never sells twice.
 * Only the person who made a sale sends it, so it is never recorded under someone else. A refused sale stays on the
 * device with the reason; a lost connection stops the round and the next one tries again.
 */
export function sendQueued(personId: string): Promise<void> {
  const running = rounds.get(personId);
  if (running) return running;
  const round = (async () => {
    try {
      for (const sale of await listQueue()) {
        if (sale.failure || sale.personId !== personId) continue;
        try {
          await api.sell(sale.businessId, sale.input, sale.idempotencyKey);
          await removeQueued(sale.ref);
        } catch (failure) {
          if (isUnreachable(failure)) return;
          await markFailed(sale, errorMessage(failure));
        }
      }
    } finally {
      rounds.delete(personId);
    }
  })();
  rounds.set(personId, round);
  return round;
}

export interface OfflineQueue {
  sales: QueuedSale[];
  summary: QueuedSummary;
  online: boolean;
  sending: boolean;
  send: () => void;
}

/** The sales waiting on this device, kept current, and sent whenever the connection comes back. */
export function useOfflineQueue(personId: string): OfflineQueue {
  const [sales, setSales] = useState<QueuedSale[]>([]);
  const [online, setOnline] = useState(() => navigator.onLine);
  const [busy, setBusy] = useState(false);
  const mounted = useRef(true);

  const refresh = useCallback(() => {
    listQueue().then(
      (all) => mounted.current && setSales(all),
      () => undefined,
    );
  }, []);

  const send = useCallback(() => {
    setBusy(true);
    sendQueued(personId)
      .catch(() => undefined)
      .finally(() => {
        if (mounted.current) setBusy(false);
        refresh();
      });
  }, [personId, refresh]);

  useEffect(() => {
    mounted.current = true;
    refresh();
    const stop = onQueueChange(refresh);
    const up = () => {
      setOnline(true);
      send();
    };
    const down = () => setOnline(false);
    window.addEventListener("online", up);
    window.addEventListener("offline", down);
    return () => {
      mounted.current = false;
      stop();
      window.removeEventListener("online", up);
      window.removeEventListener("offline", down);
    };
  }, [refresh, send]);

  const waiting = sales.some((sale) => !sale.failure && sale.personId === personId);
  useEffect(() => {
    if (!waiting) return;
    const first = window.setTimeout(send, 0);
    const timer = window.setInterval(send, RETRY_MS);
    return () => {
      window.clearTimeout(first);
      window.clearInterval(timer);
    };
  }, [waiting, send]);

  return { sales, summary: queueSummary(sales, new Date()), online, sending: busy, send };
}
