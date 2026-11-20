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
  const context = await browser.newContext({ viewport: { width: 1280, height: 900 }, acceptDownloads: true });
  const page = await context.newPage();
  page.on("console", (message) => {
    if (message.type() === "error" && !/status of 40[139]/.test(message.text())) problems.push(message.text());
  });
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));

  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: `Bodega Números ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `94${suffix}`,
    password: "los numeros del negocio",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const product = async (name, priceCents, quantity, totalCostCents) => {
    const created = await api(page, "POST", `${business}/products`, {
      kind: "PRODUCT", name, unit: "UNIT", tracking: "NONE", requiresPrescription: false,
      presentations: [{ name: "Unidad", factor: 1000, priceCents }],
    });
    await api(page, "POST", `${business}/stock-movements`, { productId: created.id, branchId: branch, action: "OPENING", quantity, totalCostCents });
    return { id: created.id, presentationId: (await api(page, "GET", `${business}/products/${created.id}`)).presentations[0].id, priceCents };
  };
  const rice = await product("Arroz Costeño", 1000, 20000, 12000);
  const milk = await product("Leche Gloria", 450, 20000, 6000);
  await product("Velas aromáticas", 800, 5000, 2000);
  const sell = (item, quantity, method) =>
    api(page, "POST", `${business}/sales`, {
      branchId: branch, payment: { method, walletConfirmed: true },
      lines: [{ productId: item.id, presentationId: item.presentationId, quantity, seenPriceCents: item.priceCents }],
    });
  await sell(rice, 3000, "CASH");
  await sell(rice, 2000, "YAPE");
  await sell(milk, 2000, "CASH");
  await api(page, "POST", `${business}/stock-movements`, { productId: milk.id, branchId: branch, action: "EXPIRED", quantity: 2000 });

  await page.goto(`${BASE}/reportes`);
  const headline = page.getByRole("region", { name: "Resumen" });
  await headline.getByText("S/ 59.00").first().waitFor();
  check("the period shows what was sold", true);
  check("profit is shown to the owner", await headline.getByText("Ganancia estimada").isVisible());
  check("the period is compared with the one before", await headline.getByText("Sin datos de la semana pasada para comparar").first().isVisible());
  const top = page.getByRole("region", { name: "Lo más vendido" });
  check("best sellers come first", (await top.getByRole("listitem").first().textContent())?.includes("Arroz Costeño") === true);
  const idle = page.getByRole("region", { name: "Lo que no se mueve" });
  check("what does not sell is listed with its value", await idle.getByText("Velas aromáticas").isVisible() && await idle.getByText("S/ 20.00", { exact: true }).isVisible());
  const losses = page.getByRole("region", { name: "Lo que se perdió" });
  check("losses are shown at cost, by reason", await losses.getByText("Vencido").isVisible() && await losses.getByText("S/ 6.00", { exact: true }).first().isVisible());
  check("payment methods are split", await page.getByRole("region", { name: "Por medio de pago" }).getByText("Yape").isVisible());
  check("the screen fits on a laptop", (await overflow(page)) <= 0);
  await page.screenshot({ path: shots + "160-reports.png", fullPage: true });

  const [download] = await Promise.all([page.waitForEvent("download"), page.getByRole("link", { name: "Descargar ventas en Excel" }).click()]);
  const path = await download.path();
  const { readFileSync } = await import("node:fs");
  const text = readFileSync(path, "utf8");
  check("sales download for Excel", download.suggestedFilename().startsWith("ventas-") && text.includes("Fecha,Hora,Código") && text.includes("Yape"), download.suggestedFilename());
  await context.close();

  const phone = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
  const small = await phone.newPage();
  await small.goto(`${BASE}/ingresar`);
  await small.getByLabel("Celular").fill(`94${suffix}`);
  await small.getByLabel("Contraseña", { exact: true }).fill("los numeros del negocio");
  await small.getByRole("button", { name: "Ingresar", exact: true }).click();
  // The owner starts on the day's overview and goes to the counter from there.
  await small.getByRole("link", { name: "Ir a vender" }).click();
  await small.getByLabel(/^Buscar/).waitFor();
  await small.getByRole("button", { name: "Más" }).click();
  await small.getByRole("link", { name: "Reportes" }).click();
  await small.getByRole("region", { name: "Resumen" }).getByText("S/ 59.00").first().waitFor();
  check("phones reach reports from the menu", true);
  check("reports fit on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "161-reports-phone.png", fullPage: true });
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
