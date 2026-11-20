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
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));

  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: `Bodega Cambios ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `93${suffix}`,
    password: "lo vendido se puede devolver",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const rice = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT", name: "Arroz Costeño", unit: "UNIT", tracking: "NONE", requiresPrescription: false,
    presentations: [{ name: "Bolsa", factor: 1000, priceCents: 1000 }],
  });
  const presentationId = (await api(page, "GET", `${business}/products/${rice.id}`)).presentations[0].id;
  await api(page, "POST", `${business}/stock-movements`, { productId: rice.id, branchId: branch, action: "OPENING", quantity: 10000, totalCostCents: 6000 });
  const sell = (quantity, method) =>
    api(page, "POST", `${business}/sales`, { branchId: branch, payment: { method, walletConfirmed: true }, lines: [{ productId: rice.id, presentationId, quantity, seenPriceCents: 1000 }] });
  const first = await sell(3000, "CASH");
  await sell(1000, "YAPE");

  await page.goto(`${BASE}/ventas`);
  await page.getByRole("button", { name: new RegExp(first.code) }).click();
  const sheet = page.getByRole("dialog", { name: `Venta ${first.code}` });
  await sheet.getByRole("button", { name: "Devolver o cambiar" }).click();
  const form = sheet.getByRole("form", { name: "Devolver productos" });
  await form.getByRole("button", { name: "Uno más de Arroz Costeño" }).click();
  await form.getByRole("button", { name: "Uno más de Arroz Costeño" }).click();
  check("the preview shows what is given back", await form.getByText("S/ 20.00").first().isVisible());
  await form.getByRole("button", { name: "Registrar devolución" }).click();
  check("a return needs a reason", await form.getByText("Escribe el motivo de la devolución.").isVisible());
  await form.getByLabel("Motivo").fill("Bolsa rota");
  await form.getByRole("button", { name: "Yape" }).click();
  await page.screenshot({ path: shots + "120-return-form.png", fullPage: true });
  await form.getByRole("button", { name: "Registrar devolución" }).click();
  await sheet.getByText("DV-00000001 · devolución").waitFor();
  check("the return is listed under the sale", await sheet.getByText("Se devolvió S/ 20.00 por Yape.").isVisible());
  check("a change can go on to a new sale", await sheet.getByRole("link", { name: "Vender el cambio" }).isVisible());
  check("a sale with returns can no longer be voided", (await sheet.getByRole("button", { name: "Anular venta" }).count()) === 0);
  const product = await api(page, "GET", `${business}/products/${rice.id}`);
  check("returned goods go back on the shelf", product.stock === 8000, String(product.stock));
  await sheet.getByRole("button", { name: "Cerrar" }).click();
  await page.getByText("Devolución DV-00000001 registrada").waitFor();
  check("the list marks the returned amount", await page.getByText("· devolución S/ 20.00").isVisible());
  check("the day shows what was returned", await page.getByText("− S/ 20.00").isVisible());

  const second = page.getByRole("button", { name: /CI-00000002/ });
  await second.click();
  const voidSheet = page.getByRole("dialog", { name: "Venta CI-00000002" });
  await voidSheet.getByRole("button", { name: "Anular venta" }).click();
  const voidForm = voidSheet.getByRole("form", { name: "Anular venta" });
  check("the void says how the money goes back", await voidForm.getByText("S/ 10.00 se devuelve por Yape.").isVisible());
  await voidForm.getByLabel("¿Por qué se anula?").fill("Se marcó dos veces");
  await voidForm.getByRole("button", { name: "Anular venta" }).click();
  await voidSheet.getByText("Venta anulada", { exact: true }).waitFor();
  check("a voided sale offers nothing else to undo", (await voidSheet.getByRole("button", { name: "Devolver o cambiar" }).count()) === 0);
  await page.screenshot({ path: shots + "121-voided-sale.png", fullPage: true });
  await voidSheet.getByRole("button", { name: "Cerrar" }).click();
  check("the list marks the voided sale", await page.getByText("· anulada").isVisible());
  await context.close();

  const phone = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
  const small = await phone.newPage();
  await small.goto(`${BASE}/ingresar`);
  await small.getByLabel("Celular").fill(`93${suffix}`);
  await small.getByLabel("Contraseña", { exact: true }).fill("lo vendido se puede devolver");
  await small.getByRole("button", { name: "Ingresar", exact: true }).click();
  // The owner starts on the day's overview and goes to the counter from there.
  await small.getByRole("link", { name: "Ir a vender" }).click();
  await small.getByLabel(/^Buscar/).waitFor();
  await small.goto(`${BASE}/ventas`);
  await small.getByRole("button", { name: new RegExp(first.code) }).click();
  const phoneSheet = small.getByRole("dialog", { name: `Venta ${first.code}` });
  await phoneSheet.getByRole("button", { name: "Devolver o cambiar" }).click();
  await phoneSheet.getByRole("button", { name: "Uno más de Arroz Costeño" }).click();
  check("the return form fits on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "122-return-phone.png", fullPage: true });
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
