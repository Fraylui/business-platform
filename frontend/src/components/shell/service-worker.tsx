"use client";

import { useEffect } from "react";

/**
 * Installs the worker that keeps the screens on the device, so the counter opens without internet. The files this page
 * already loaded are handed to it too, because the first visit happens before the worker can see them.
 */
export function ServiceWorker() {
  useEffect(() => {
    if (!("serviceWorker" in navigator) || process.env.NODE_ENV !== "production") return;
    navigator.serviceWorker
      .register("/sw.js")
      .then(() => navigator.serviceWorker.ready)
      .then((registration) => {
        const loaded = performance
          .getEntriesByType("resource")
          .map((entry) => entry.name)
          .filter((url) => url.startsWith(`${location.origin}/_next/static/`));
        registration.active?.postMessage({ type: "keep", urls: [...loaded, location.href] });
      })
      .catch(() => undefined);
  }, []);
  return null;
}
