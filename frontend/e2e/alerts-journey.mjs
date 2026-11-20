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
    if (message.type() === "error" && !/status of 40[139]/.test(message.text())) problems.push(message.text());
  });
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${page.url()} ${error.message}`));

  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: `Bodega Avisos ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `91${suffix}`,
    password: "lo que pide atencion",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const created = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT", name: "Leche Gloria azul", unit: "UNIT", tracking: "NONE", requiresPrescription: false, minimumStock: 10000,
    presentations: [{ name: "Unidad", factor: 1000, priceCents: 450 }],
  });
  await api(page, "POST", `${business}/stock-movements`, { productId: created.id, branchId: branch, action: "OPENING", quantity: 3000, totalCostCents: 900 });

  await page.goto(`${BASE}/inicio`);
  await page.getByRole("region", { name: "Pide tu atención" }).getByText("Leche Gloria azul").waitFor();
  check("the home shows what needs attention", true);

  await page.getByRole("button", { name: /^Avisos/ }).first().click();
  await page.getByRole("link", { name: "Ver avisos y ajustes" }).click();
  await page.getByRole("heading", { name: "Avisos", level: 1 }).waitFor();
  const now = page.getByRole("region", { name: "Ahora" });
  await now.getByText("Leche Gloria azul").waitFor();
  check("the bell leads to the alerts screen", true);

  await page.getByRole("region", { name: "Lo que tú recibes" }).getByRole("switch", { name: "Poco stock" }).click();
  await now.getByText("Todo en orden por ahora.").waitFor();
  check("muting an alert hides it only for this person", true);
  await page.getByRole("region", { name: "Lo que tú recibes" }).getByRole("switch", { name: "Poco stock" }).click();
  await now.getByText("Leche Gloria azul").waitFor();
  check("turning it back on shows it again", true);

  const rules = page.getByRole("region", { name: "Reglas del negocio" });
  const credit = rules.getByLabel("Fiado atrasado: días");
  await credit.fill("15");
  await credit.press("Enter");
  await rules.getByText("Guardado para todos").waitFor();
  const settings = await api(page, "GET", `${business}/alert-settings`);
  check("the owner changes when an alert fires", settings.overdueCreditDays === 15, String(settings.overdueCreditDays));
  await rules.getByRole("switch", { name: "Poco stock" }).click();
  await now.getByText("Todo en orden por ahora.").waitFor();
  check("a business rule turned off clears the alert", true);
  check("the device offers to turn notifications on", await page.getByRole("button", { name: "Activar avisos en este celular" }).isVisible());
  await page.screenshot({ path: shots + "170-alerts.png", fullPage: true });
  await context.close();

  const phone = await browser.newContext({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true });
  const small = await phone.newPage();
  small.on("pageerror", (error) => problems.push(`PAGEERROR ${small.url()} ${error.message}`));
  await small.goto(`${BASE}/ingresar`);
  await small.getByLabel("Celular").fill(`91${suffix}`);
  await small.getByLabel("Contraseña", { exact: true }).fill("lo que pide atencion");
  await small.getByRole("button", { name: "Ingresar", exact: true }).click();
  await small.getByRole("heading", { level: 1, name: /^Buen/ }).waitFor();
  check("the owner lands on the home", new URL(small.url()).pathname === "/inicio");
  await small.goto(`${BASE}/avisos`);
  await small.getByRole("heading", { name: "Reglas del negocio" }).waitFor();
  check("alerts fit on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "171-alerts-phone.png", fullPage: true });
  await phone.close();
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
