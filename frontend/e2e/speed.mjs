// Measures how fast the main screens show their main content on a modest phone: a 4x slower processor and a slow 4G
// network, the conditions of many of our customers. Usage: node e2e/speed.mjs (needs pnpm start and the backend).
import { chromium } from "playwright-core";

const BASE = process.env.JOURNEY_URL ?? "http://localhost:4173";
const phone = `95${String(Date.now()).slice(-7)}`;
const password = "una prueba de velocidad";
const BUDGET_MS = 2500;

const browser = await chromium.launch({ channel: "chrome", headless: true });
const results = [];
try {
  const context = await browser.newContext({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true });
  const page = await context.newPage();
  const cdp = await context.newCDPSession(page);
  await cdp.send("Emulation.setCPUThrottlingRate", { rate: 4 });
  await cdp.send("Network.emulateNetworkConditions", { offline: false, latency: 150, downloadThroughput: (1.6 * 1024 * 1024) / 8, uploadThroughput: (750 * 1024) / 8 });

  const largestPaint = () =>
    page.evaluate(
      () =>
        new Promise((resolve) => {
          let last = 0;
          new PerformanceObserver((list) => {
            for (const entry of list.getEntries()) last = entry.startTime;
          }).observe({ type: "largest-contentful-paint", buffered: true });
          setTimeout(() => resolve(Math.round(last)), 2500);
        }),
    );

  await page.goto(`${BASE}/ingresar`, { waitUntil: "load" });
  results.push(["Ingreso (primera visita)", await largestPaint()]);

  await page.evaluate(
    async ({ phone, password }) => {
      await fetch("/api/v1/me");
      const csrf = decodeURIComponent(document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1] ?? "");
      const response = await fetch("/api/v1/onboarding/businesses", {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": csrf, "Idempotency-Key": crypto.randomUUID() },
        body: JSON.stringify({
          tradeName: "Bodega Rápida", districtCode: "050101", categoryCodes: ["neighborhood-store"],
          ownerFirstNames: "Rosa", ownerPaternalSurname: "Quispe", ownerMaternalSurname: "Huamán", phone, password,
        }),
      });
      if (!response.ok) throw new Error(`No se pudo crear el negocio de prueba: ${response.status}`);
    },
    { phone, password },
  );

  for (const [name, path] of [["Inicio", "/inicio"], ["Mostrador", "/"], ["Productos", "/productos"]]) {
    await page.goto(`${BASE}${path}`, { waitUntil: "load" });
    // The screen's own data must have arrived, and the page must still be the one asked for, not the sign-in.
    await page.waitForLoadState("networkidle");
    if (new URL(page.url()).pathname !== path) throw new Error(`${name} terminó en ${page.url()}`);
    results.push([name, await largestPaint()]);
  }
} finally {
  await browser.close();
}

let slow = 0;
for (const [name, ms] of results) {
  const ok = ms > 0 && ms <= BUDGET_MS;
  if (!ok) slow += 1;
  console.log(`${ok ? "PASS" : "SLOW"}  ${name}: ${ms} ms (meta ${BUDGET_MS} ms)`);
}
process.exit(slow ? 1 : 0);
