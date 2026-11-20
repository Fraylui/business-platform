import { chromium } from "playwright-core";
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

const NEWLINE = "\r\n";
const BOM = "﻿";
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
  await api(page, "POST", "/onboarding/businesses", {
    tradeName: `Bodega Nueva ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `92${suffix}`,
    password: "empiezo en minutos",
  });

  await page.goto(`${BASE}/inicio`);
  const steps = page.getByRole("region", { name: "Para empezar" });
  await steps.getByText("0 de 5 listos").waitFor();
  check("a new business sees what is left to set up", true);
  await steps.getByRole("button", { name: "Trabajo solo" }).click();
  await steps.getByText("1 de 5 listos").waitFor();
  check("saying I work alone completes the team step", true);
  await page.screenshot({ path: shots + "190-setup.png", fullPage: true });

  await steps.getByRole("link", { name: "Agregar productos" }).click();
  await page.getByRole("button", { name: /Importar desde Excel|Desde Excel/ }).first().click();
  const sheet = [
    "Nombre;Marca;Línea;Unidad;Precio;Código de barras;Stock inicial;Costo unitario;Stock mínimo",
    "Leche Gloria azul;Gloria;Lácteos;und;4,50;;24;3,20;6",
    "Arroz extra;Costeño;Abarrotes;kg;4,20;;50;3,10;10",
    "Azúcar rubia;;Abarrotes;kg;;;;;",
  ].join(NEWLINE);
  await page.locator('input[type="file"]').setInputFiles({ name: "productos.csv", mimeType: "text/csv", buffer: Buffer.from(BOM + sheet, "utf8") });
  await page.getByText("Falta el precio de Azúcar rubia.").waitFor();
  check("the preview explains a row with an error", true);
  check("an import with errors cannot be confirmed", (await page.getByRole("button", { name: /^Importar \d/ }).count()) === 0);

  await page.locator('input[type="file"]').setInputFiles({
    name: "productos.csv",
    mimeType: "text/csv",
    buffer: Buffer.from(BOM + sheet.split(NEWLINE).slice(0, 3).join(NEWLINE), "utf8"),
  });
  await page.getByRole("button", { name: "Importar 2 productos" }).click();
  await page.getByText("2 productos importados").waitFor();
  check("a sheet of products is imported at once", await page.getByText("Arroz extra").first().isVisible());

  await page.goto(`${BASE}/inicio`);
  await page.getByRole("region", { name: "Para empezar" }).getByText("2 de 5 listos").waitFor();
  check("importing with stock completes the products step", true);
  await page.getByRole("button", { name: "Ocultar la lista para empezar" }).click();
  await page.getByRole("region", { name: "Para empezar" }).waitFor({ state: "detached" });
  check("the owner can hide the list", true);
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
