"use client";

import { Search } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { api, type ProductSummary } from "@/lib/api";

/** Finds a product of the business by name, leaving out the ones given. */
export function ProductPicker({ businessId, exclude, label, onPick }: { businessId: string; exclude: string[]; label: string; onPick: (item: ProductSummary) => void }) {
  const [typed, setTyped] = useState("");
  const [found, setFound] = useState<ProductSummary[]>([]);
  const request = useRef(0);
  const excluded = exclude.join("|");

  useEffect(() => {
    const text = typed.trim();
    const current = ++request.current;
    if (text.length < 2) return;
    const timer = window.setTimeout(() => {
      api.products(businessId, { search: text }).then(
        (page) => current === request.current && setFound(page.items.filter((item) => !excluded.split("|").includes(item.id)).slice(0, 6)),
        () => undefined,
      );
    }, 220);
    return () => window.clearTimeout(timer);
  }, [businessId, typed, excluded]);

  return (
    <div className="relative">
      <Search className="pointer-events-none absolute top-3.5 left-3 size-4 text-ink-soft" aria-hidden />
      <input
        type="search"
        aria-label={label}
        placeholder={label}
        value={typed}
        onChange={(event) => {
          setTyped(event.target.value);
          if (event.target.value.trim().length < 2) setFound([]);
        }}
        className="h-11 w-full rounded-lg border border-rule-strong pl-9 pr-3"
      />
      {typed.trim().length >= 2 && found.length > 0 && (
        <ul className="mt-1 divide-y divide-rule-soft rounded-lg border border-rule-soft">
          {found.map((item) => (
            <li key={item.id}>
              <button
                type="button"
                className="min-h-11 w-full px-3 text-left hover:bg-shelf"
                onClick={() => {
                  onPick(item);
                  setTyped("");
                  setFound([]);
                }}
              >
                {item.name}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
