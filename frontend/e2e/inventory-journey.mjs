import { chromium } from "playwright-core";
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

const BASE = process.env.JOURNEY_URL ?? "http://localhost:4173";
const shots = fileURLToPath(new URL("./screenshots/", import.meta.url));
mkdirSync(shots, { recursive: true });
const browser = await chromium.launch({ channel: "chrome", headless: true });
const results = [];
const problems = [];
let rejectionExpected = false;
const check = (name, ok, extra = "") => results.push(`${ok ? "PASS" : "FAIL"}  ${name}${extra ? " -> " + extra : ""}`);
const suffix = String(Date.now()).slice(-7);
const inDays = (days) => new Date(Date.now() + days * 86_400_000).toISOString().slice(0, 10);

async function open(width, height, options = {}) {
  const context = await browser.newContext({ viewport: { width, height }, hasTouch: width < 900, isMobile: width < 700, ...options });
  const page = await context.newPage();
  page.on("console", (message) => {
    if (message.type() !== "error" || /status of 40[13]/.test(message.text())) return;
    if (rejectionExpected && /status of 4(09|22)/.test(message.text())) return;
    problems.push(message.text());
  });
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));
  return { context, page };
}

const overflow = (page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
const dialog = (page) => page.getByRole("dialog");

try {
  const { context, page } = await open(360, 740);
  await page.goto(`${BASE}/ingresar`);
  await page.evaluate(
    async (body) => {
      const response = await fetch("/api/v1/onboarding/businesses", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) });
      if (!response.ok) throw new Error(`Registration answered ${response.status}`);
    },
    {
      tradeName: `Botica y Bazar ${suffix}`,
      districtCode: "050101",
      categoryCodes: ["pharmacy", "phone-store"],
      ownerFirstNames: "Rosa Elena",
      ownerPaternalSurname: "Quispe",
      ownerMaternalSurname: "Huamán",
      phone: `97${suffix}`,
      password: "el inventario siempre cuadra",
    },
  );

  await page.goto(`${BASE}/`);
  await page.getByRole("link", { name: "Productos" }).click();
  await page.getByText("Tu estante está vacío").waitFor();
  check("an empty shelf explains what to do", true);
  await page.screenshot({ path: shots + "70-products-empty.png" });

  await page.getByRole("button", { name: "Agregar", exact: true }).click();
  await dialog(page).getByLabel("Nombre").fill("Paracetamol 500 mg");
  check("the form shows what this business needs", await dialog(page).getByRole("button", { name: "Vencimiento y lote" }).isVisible());
  check("the form hides what this business does not use", (await dialog(page).getByText("Sirve para").count()) === 0);
  await dialog(page).getByLabel("Se vende como").fill("Pastilla");
  await dialog(page).getByLabel("Precio de venta (S/)").fill("0,50");
  await dialog(page).getByRole("button", { name: "Agregar otra presentación" }).click();
  await dialog(page).getByLabel("Se vende como").nth(1).fill("Blíster x10");
  await dialog(page).getByLabel(/Contiene/).nth(1).fill("10");
  await dialog(page).getByLabel("Precio de Blíster x10 (S/)").fill("4");
  await dialog(page).getByRole("button", { name: "Vencimiento y lote" }).click();
  await dialog(page).getByLabel(/Avísame cuando queden/).fill("20");
  await dialog(page).getByLabel(/^Cantidad/).fill("15");
  await dialog(page).getByLabel("Vence el").fill(inDays(30));
  await dialog(page).getByLabel("Lote (opcional)").fill("a214");
  await dialog(page).getByLabel(/Te costó cada/).fill("0,20");
  await page.screenshot({ path: shots + "71-product-form.png", fullPage: true });
  await dialog(page).getByRole("button", { name: "Guardar producto" }).click();
  await dialog(page).getByText("15 und.").first().waitFor();
  check("a product is saved with its opening stock", true);
  check("the lot appears with its expiry", await dialog(page).getByText("A214").first().isVisible());
  check("cost is calculated from the unit cost", await dialog(page).getByText("S/ 3.00").isVisible());
  check("the card names the product", await dialog(page).getByRole("heading", { name: "Paracetamol 500 mg" }).isVisible());
  await page.screenshot({ path: shots + "72-product-card.png", fullPage: true });

  await dialog(page).getByRole("button", { name: "Registrar entrada o salida" }).click();
  await dialog(page).getByRole("button", { name: "Salió" }).click();
  await dialog(page).getByLabel(/^Cantidad/).fill("99");
  rejectionExpected = true;
  await dialog(page).getByRole("button", { name: "Registrar", exact: true }).click();
  await dialog(page).getByText("No hay suficiente stock para esta salida.").waitFor();
  rejectionExpected = false;
  check("stock cannot go below zero", true);
  await dialog(page).getByLabel(/^Cantidad/).fill("5");
  await page.screenshot({ path: shots + "73-stock-form.png", fullPage: true });
  await dialog(page).getByRole("button", { name: "Registrar", exact: true }).click();
  const card = page.getByRole("dialog", { name: "Producto", exact: true });
  await card.getByText("10 und.").first().waitFor();
  check("an exit updates the stock", true);
  await card.getByRole("region", { name: "Historial de movimientos" }).getByText("Merma o daño").waitFor();
  check("the history shows the movement", true);
  await card.getByRole("button", { name: "Cerrar" }).click();

  await page.getByRole("button", { name: /Se acaban/ }).click();
  await page.getByRole("button", { name: /Paracetamol/ }).waitFor();
  check("low stock can be filtered", true);
  await page.getByRole("button", { name: /Por vencer/ }).click();
  await page.getByText(/^Vence /).first().waitFor();
  check("products close to expiring can be filtered", true);
  await page.screenshot({ path: shots + "74-products-list.png" });
  await page.getByRole("button", { name: /^\d+ Productos|Productos/ }).first().click();

  await page.getByLabel("Buscar por nombre, marca o código de barras").fill("PARACETAMOL");
  await page.getByRole("button", { name: /Paracetamol/ }).waitFor();
  check("search ignores capital letters", true);
  await page.getByLabel("Buscar por nombre, marca o código de barras").fill("");

  await page.getByRole("button", { name: "Agregar", exact: true }).click();
  await dialog(page).getByLabel("Nombre").fill("Celular Galaxy A15");
  await dialog(page).getByLabel("Precio de venta (S/)").fill("699");
  await dialog(page).getByRole("button", { name: "Número de serie" }).click();
  await dialog(page).getByLabel("Es un celular: revisar que el IMEI sea válido").check();
  await dialog(page).getByLabel("IMEI, uno por línea").fill("490154203237519");
  rejectionExpected = true;
  await dialog(page).getByRole("button", { name: "Guardar producto" }).click();
  await dialog(page).getByText(/El IMEI 490154203237519 no es válido/).waitFor();
  rejectionExpected = false;
  check("a mistyped IMEI is detected", true);
  await dialog(page).getByLabel("IMEI, uno por línea").fill("490154203237518\n356938035643809");
  await dialog(page).getByRole("button", { name: "Guardar producto" }).click();
  const phone = page.getByRole("dialog", { name: "Producto", exact: true });
  await phone.getByText("2 números de serie disponibles").waitFor();
  check("a corrected IMEI completes the same product", true);
  await phone.getByLabel("Buscar un producto para ofrecer en su lugar").fill("paracetamol");
  await phone.getByRole("button", { name: /Paracetamol 500 mg.*Agregar/ }).click();
  await phone.getByRole("button", { name: "Quitar Paracetamol 500 mg" }).waitFor();
  await page.waitForTimeout(400);
  const saved = await page.evaluate(async () => {
    const business = (await (await fetch("/api/v1/me")).json()).businesses[0].id;
    const items = (await (await fetch(`/api/v1/businesses/${business}/products?search=galaxy`)).json()).items;
    return (await (await fetch(`/api/v1/businesses/${business}/products/${items[0].id}/alternatives`)).json()).map((item) => item.name);
  });
  check("the owner chooses what to offer instead", saved.join() === "Paracetamol 500 mg", saved.join());
  await page.screenshot({ path: shots + "75-alternatives.png", fullPage: true });
  await phone.getByRole("button", { name: "Cerrar" }).click();
  await page.getByLabel("Buscar por nombre, marca o código de barras").fill("galaxy");
  await page.getByRole("button", { name: /Celular Galaxy A15/ }).waitFor();
  check("a retry does not duplicate the product", (await page.getByRole("button", { name: /Celular Galaxy A15/ }).count()) === 1);
  await page.getByLabel("Buscar por nombre, marca o código de barras").fill("");

  await page.getByRole("button", { name: "Funciones", exact: true }).click();
  await dialog(page).getByLabel(/Tallas y colores/).check();
  await dialog(page).getByRole("button", { name: "Guardar" }).click();
  await page.getByText("Funciones guardadas").waitFor();
  await page.getByRole("button", { name: "Agregar", exact: true }).click();
  check("a business can turn on any function", await dialog(page).getByRole("button", { name: "Agregar variante" }).isVisible());
  await dialog(page).getByRole("button", { name: "Cerrar" }).click();
  check("the products screen fits on a phone", (await overflow(page)) <= 0);
  await context.close();
} catch (error) {
  results.push(`FAIL  SCRIPT STOPPED -> ${error.message.split("\n").slice(0, 5).join(" ")}`);
}

await browser.close();
console.log(results.join("\n"));
console.log("\nCONSOLE PROBLEMS:", problems.length);
console.log([...new Set(problems)].slice(0, 8).join("\n"));
const failed = results.filter((line) => line.startsWith("FAIL ")).length;
console.log(`FAILED: ${failed} of ${results.length}`);
process.exitCode = failed > 0 || problems.length > 0 ? 1 : 0;
