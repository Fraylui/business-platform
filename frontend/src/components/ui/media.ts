"use client";

import { useSyncExternalStore } from "react";

/** True while the media query matches; layouts that change shape draw only the version that fits. */
export function useMedia(query: string): boolean {
  return useSyncExternalStore(
    (onChange) => {
      const list = window.matchMedia(query);
      list.addEventListener("change", onChange);
      return () => list.removeEventListener("change", onChange);
    },
    () => window.matchMedia(query).matches,
    () => false,
  );
}

/** Wide enough for a table with several columns. */
export const TABLE_WIDTH = "(min-width: 48rem)";
