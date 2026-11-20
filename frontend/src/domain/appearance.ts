import type { components } from "@/lib/api-contract";

export type BrandAccent = components["schemas"]["AppearanceView"]["accent"];

interface AccentTone {
  label: string;
  /** OKLCH hue and chroma; lightness comes from the theme so contrast holds in light and dark. */
  hue: number;
  chroma: number;
}

/** The colors a business can pick. PLATFORM leaves the platform's own brand color. */
export const ACCENTS: Record<BrandAccent, AccentTone> = {
  PLATFORM: { label: "Original", hue: 38, chroma: 0.19 },
  ORANGE: { label: "Naranja", hue: 55, chroma: 0.17 },
  RED: { label: "Rojo", hue: 25, chroma: 0.2 },
  ROSE: { label: "Rosa", hue: 0, chroma: 0.19 },
  VIOLET: { label: "Violeta", hue: 295, chroma: 0.17 },
  BLUE: { label: "Azul", hue: 258, chroma: 0.17 },
  TEAL: { label: "Turquesa", hue: 195, chroma: 0.11 },
  GREEN: { label: "Verde", hue: 150, chroma: 0.14 },
  AMBER: { label: "Ámbar", hue: 70, chroma: 0.14 },
  GRAPHITE: { label: "Grafito", hue: 255, chroma: 0.02 },
};

export const ACCENT_ORDER = Object.keys(ACCENTS) as BrandAccent[];

/** CSS custom properties that paint the accent; empty for the platform color, which the stylesheet already has. */
export function accentStyle(accent: BrandAccent): Record<string, string> {
  if (accent === "PLATFORM") return {};
  const tone = ACCENTS[accent];
  return { "--accent-h": String(tone.hue), "--accent-c": String(tone.chroma) };
}

export function isAccent(value: unknown): value is BrandAccent {
  return typeof value === "string" && Object.hasOwn(ACCENTS, value);
}
