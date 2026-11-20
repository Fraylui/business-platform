import type { Me } from "@/lib/api";

const KEY = "signed-in-person";

/** Who signed in on this device, kept only so the counter can open without internet. Signing out forgets it. */
export function rememberPerson(person: Me): void {
  try {
    window.localStorage.setItem(KEY, JSON.stringify(person));
  } catch {
    // Without storage the counter simply needs internet to open.
  }
}

export function rememberedPerson(): Me | null {
  try {
    const saved = window.localStorage.getItem(KEY);
    return saved ? (JSON.parse(saved) as Me) : null;
  } catch {
    return null;
  }
}

export function forgetPerson(): void {
  try {
    window.localStorage.removeItem(KEY);
  } catch {
    // Nothing was kept.
  }
}
