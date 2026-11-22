"use client";

import { useEffect, useState } from "react";
import { api, errorMessage, type CustomerSummary } from "@/lib/api";

/**
 * Looks customers up as the person types, a moment after they stop. Shared by every picker so they all search the
 * same way: by name, surname, phone or document.
 */
export function useCustomerSearch(businessId: string, text: string) {
  const [found, setFound] = useState<{ text: string; items: CustomerSummary[] } | null>(null);
  const [problem, setProblem] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    const timer = window.setTimeout(() => {
      api.customers(businessId, text).then(
        (items) => {
          if (active) setFound({ text, items });
        },
        (reason: unknown) => {
          if (active) setProblem(errorMessage(reason));
        },
      );
    }, 180);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [businessId, text]);

  return { items: found?.text === text ? found.items : null, problem };
}
