"use client";

import { createContext, useContext, useMemo, useState, type ReactNode } from "react";
import { chooseActiveBusiness } from "@/domain/active-business";
import type { BusinessSummary } from "@/lib/api";

const STORAGE_KEY = "active-business";

interface ActiveBusiness {
  business: BusinessSummary | null;
  businesses: BusinessSummary[];
  select: (businessId: string) => void;
}

const ActiveBusinessContext = createContext<ActiveBusiness | null>(null);

function rememberedBusiness(): string | null {
  try {
    return window.localStorage.getItem(STORAGE_KEY);
  } catch {
    return null;
  }
}

function remember(businessId: string) {
  try {
    window.localStorage.setItem(STORAGE_KEY, businessId);
  } catch {
    // The choice still applies until the page is closed.
  }
}

/** Remembers a preference only; the server decides what the person can do in each business. */
export function ActiveBusinessProvider({ businesses, children }: { businesses: BusinessSummary[]; children: ReactNode }) {
  const [selectedId, setSelectedId] = useState(rememberedBusiness);
  const value = useMemo<ActiveBusiness>(
    () => ({
      business: chooseActiveBusiness(businesses, selectedId),
      businesses,
      select: (businessId) => {
        setSelectedId(businessId);
        remember(businessId);
      },
    }),
    [businesses, selectedId],
  );
  return <ActiveBusinessContext.Provider value={value}>{children}</ActiveBusinessContext.Provider>;
}

export function useActiveBusiness(): ActiveBusiness {
  const value = useContext(ActiveBusinessContext);
  if (!value) throw new Error("useActiveBusiness must be used inside ActiveBusinessProvider");
  return value;
}
