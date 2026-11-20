import { accentStyle, type BrandAccent } from "@/domain/appearance";

export type ThemeChoice = "light" | "dark" | "system";

const KEY = "theme";
const ACCENT_KEY = "accent";

/** The person's saved choice; "system" follows the device. */
export function readTheme(): ThemeChoice {
  try {
    const saved = localStorage.getItem(KEY);
    return saved === "light" || saved === "dark" ? saved : "system";
  } catch {
    return "system";
  }
}

export function applyTheme(choice: ThemeChoice) {
  const root = document.documentElement;
  if (choice === "system") root.removeAttribute("data-theme");
  else root.setAttribute("data-theme", choice);
  try {
    if (choice === "system") localStorage.removeItem(KEY);
    else localStorage.setItem(KEY, choice);
  } catch {
    // Without storage the choice lasts until the page closes.
  }
}

/** Paints the business color now and remembers it for the next visit's first paint. */
export function applyAccent(accent: BrandAccent) {
  const root = document.documentElement;
  const style = accentStyle(accent);
  root.style.removeProperty("--accent-h");
  root.style.removeProperty("--accent-c");
  Object.entries(style).forEach(([name, value]) => root.style.setProperty(name, value));
  try {
    if (accent === "PLATFORM") localStorage.removeItem(ACCENT_KEY);
    else localStorage.setItem(ACCENT_KEY, `${style["--accent-h"]} ${style["--accent-c"]}`);
  } catch {
    // Without storage the color still applies once the business loads.
  }
}

/** Runs before the first paint so a dark choice or a business color never flashes the defaults. */
export const themeBootScript = `try{var d=document.documentElement,t=localStorage.getItem("${KEY}");if(t==="light"||t==="dark")d.setAttribute("data-theme",t);var a=(localStorage.getItem("${ACCENT_KEY}")||"").split(" "),h=Number(a[0]),c=Number(a[1]);if(a.length===2&&h>=0&&h<=360&&c>=0&&c<=0.4){d.style.setProperty("--accent-h",String(h));d.style.setProperty("--accent-c",String(c))}}catch(e){}`;
