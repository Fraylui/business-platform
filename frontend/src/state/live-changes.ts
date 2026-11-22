"use client";

import { useEffect, useRef } from "react";

export interface LiveChange {
  type: string;
  branchId: string;
}

/** How long to wait after a change before reloading, so a burst of sales reloads the screen once. */
const SETTLE_MS = 600;

/**
 * Calls back when something the screen shows changed in another device, such as a sale at the other register. The
 * signal carries only what kind of thing happened: the screen reloads its own data with its own permissions.
 * EventSource reconnects by itself after a dropped connection.
 */
export function useLiveChanges(businessId: string | null, types: string[], onChange: (change: LiveChange) => void) {
  const callback = useRef(onChange);
  const wanted = types.join("|");

  useEffect(() => {
    callback.current = onChange;
  });

  useEffect(() => {
    if (!businessId || typeof EventSource === "undefined") return;
    const listened = new Set(wanted.split("|"));
    const source = new EventSource(`/api/v1/businesses/${businessId}/live`);
    let timer: ReturnType<typeof setTimeout> | undefined;
    source.addEventListener("change", (message) => {
      let change: LiveChange;
      try {
        change = JSON.parse((message as MessageEvent<string>).data) as LiveChange;
      } catch {
        return;
      }
      if (!listened.has(change.type)) return;
      clearTimeout(timer);
      timer = setTimeout(() => callback.current(change), SETTLE_MS);
    });
    return () => {
      clearTimeout(timer);
      source.close();
    };
  }, [businessId, wanted]);
}

/** What moves the money on screen: sales, their corrections and the cash drawer. */
export const MONEY_CHANGES = ["sale.completed", "sale.voided", "return.recorded", "cash.closed"];
