"use client";

import { useMemo } from "react";
import { encode } from "uqr";

/** A QR drawn as one SVG path, black on white in every theme so any phone camera reads it. */
export function QrCode({ value, label, className }: { value: string; label: string; className?: string }) {
  const { path, size } = useMemo(() => {
    const { data, size: modules } = encode(value, { border: 2 });
    const squares = data.flatMap((row, y) => row.flatMap((dark, x) => (dark ? [`M${x} ${y}h1v1h-1z`] : [])));
    return { path: squares.join(""), size: modules };
  }, [value]);
  return (
    <svg viewBox={`0 0 ${size} ${size}`} role="img" aria-label={label} className={`bg-white ${className ?? ""}`}>
      <path d={path} fill="#000" />
    </svg>
  );
}
