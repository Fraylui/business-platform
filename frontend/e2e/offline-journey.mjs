import { chromium } from "playwright-core";
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

const BASE = process.env.JOURNEY_URL ?? "http://localhost:4173";
const shots = fileURLToPath(new URL("./screenshots/", import.meta.url));
mkdirSync(shots, { recursive: true });
const browser = await chromium.launch({ channel: "chrome", headless: true });
const results = [];
const problems = [];
const check = (name, ok, extra = "") => results.push(`${ok ? "PASS" : "FAIL"}  ${name}${extra ? " -> " + extra : ""}`);
const suffix = String(Date.now()).slice(-7);
const overflow = (page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);

async function api(page, method, path, body) {
  return page.evaluate(
    async ({ method, path, body }) => {
      if (!document.cookie.includes("XSRF-TOKEN")) await fetch("/api/v1/me");
      const csrf = decodeURIComponent(document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1] ?? "");
      const response = await fetch(`/api/v1${path}`, {
        method,
        headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": csrf, "Idempotency-Key": crypto.randomUUID() },
        body: body ? JSON.stringify(body) : undefined,
      });
      if (!response.ok) throw new Error(`${method} ${path} answered ${response.status}: ${await response.text()}`);
      const text = await response.text();
      return text ? JSON.parse(text) : null;
    },
    { method, path, body },
  );
}

try {
  const context = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  const page = await context.newPage();
  page.on("console", (message) => {
    // Requests that fail on purpose while the network is cut are expected here.
    if (message.type() === "error" && !/status of 40[139]|Failed to load resource|ERR_INTERNET_DISCONNECTED/.test(message.text())) problems.push(message.text());
  });
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${page.url()} ${error.message}`));

  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: `Bodega Sin Señal ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `90${suffix}`,
    password: "se vende aunque no haya senal",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  for (const [name, price] of [["Leche Gloria azul", 450], ["Pan francés", 30]]) {
    const created = await api(page, "POST", `${business}/products`, {
      kind: "PRODUCT", name, unit: "UNIT", tracking: "NONE", requiresPrescription: false,
      presentations: [{ name: "Unidad", factor: 1000, priceCents: price }],
    });
    await api(page, "POST", `${business}/stock-movements`, { productId: created.id, branchId: branch, action: "OPENING", quantity: 50000, totalCostCents: 1000 });
  }

  await page.goto(`${BASE}/`);
  await page.getByLabel(/^Buscar/).waitFor();
  // The counter keeps the catalog on the device in the background.
  await page.waitForFunction(
    () =>
      new Promise((resolve) => {
        const opened = indexedDB.open("counter");
        opened.onsuccess = () => {
          const database = opened.result;
          if (!database.objectStoreNames.contains("snapshots")) return resolve(false);
          const count = database.transaction("snapshots").objectStore("snapshots").count();
          count.onsuccess = () => resolve(count.result > 0);
        };
        opened.onerror = () => resolve(false);
      }),
    null,
    { timeout: 20000 },
  );
  await page.evaluate(() => navigator.serviceWorker.ready);
  await page.waitForTimeout(1500);
  check("the counter keeps its catalog on the device", true);

  await context.setOffline(true);
  await page.getByLabel(/^Buscar/).fill("leche");
  await page.getByRole("button", { name: /Agregar Leche Gloria azul/ }).first().click();
  check("products are found without internet", true);
  await page.getByRole("button", { name: /^Cobrar/ }).first().click();
  await page.getByText(/^SN-[A-Z2-9]{4}-0001$/).first().waitFor();
  check("the sale is kept with a provisional ticket", true);
  await page.getByText(/Sin internet\. 1 venta guardada/).waitFor();
  check("the counter says the sale waits on the device", true);

  await page.reload();
  await page.getByLabel(/^Buscar/).waitFor({ timeout: 20000 });
  check("the counter opens without internet", true);
  await page.screenshot({ path: shots + "180-offline-counter.png" });

  await context.setOffline(false);
  await page.waitForFunction(
    () =>
      new Promise((resolve) => {
        const opened = indexedDB.open("counter");
        opened.onsuccess = () => {
          const count = opened.result.transaction("queue").objectStore("queue").count();
          count.onsuccess = () => resolve(count.result === 0);
        };
      }),
    null,
    { timeout: 45000, polling: 1000 },
  );
  let day = { sales: [] };
  for (let round = 0; round < 10 && day.sales.length === 0; round += 1) {
    day = await api(page, "GET", `${business}/branches/${branch}/sales`);
    if (day.sales.length === 0) await page.waitForTimeout(1000);
  }
  const offline = day.sales.filter((sale) => sale.code && sale.totalCents === 450);
  check("the sale reaches the server once when the connection returns", offline.length === 1, JSON.stringify(day.sales.map((sale) => sale.code)));
  const detail = await api(page, "GET", `${business}/sales/${offline[0].id}`);
  check("it keeps the reference of its ticket", /^SN-[A-Z2-9]{4}-0001$/.test(detail.offlineRef ?? ""), String(detail.offlineRef));
  await page.getByText("Sin internet", { exact: false }).waitFor({ state: "detached", timeout: 15000 }).catch(() => undefined);
  check("the strip goes away once everything is sent", !(await page.getByRole("status").filter({ hasText: /Sin internet|por subir|Subiendo/ }).isVisible()));
  await context.close();
} catch (error) {
  check("journey finished", false, String(error).slice(0, 400));
} finally {
  await browser.close();
}

console.log(results.join("\n"));
if (problems.length) console.log(`CONSOLE PROBLEMS:\n${problems.join("\n")}`);
const failed = results.filter((line) => line.startsWith("FAIL")).length;
console.log(`\n${results.length - failed} passed, ${failed} failed, ${problems.length} console problems`);
process.exit(failed || problems.length ? 1 : 0);
