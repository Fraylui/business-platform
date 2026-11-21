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
const phone = `93${suffix}`;
const password = "el color de mi negocio";
const overflow = (page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
const accentHue = (page) => page.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue("--accent-h").trim());

async function signIn(page) {
  await page.goto(`${BASE}/ingresar`);
  await page.getByLabel("Celular").fill(phone);
  await page.getByLabel("Contraseña", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Ingresar", exact: true }).click();
  await page.waitForURL((url) => !url.pathname.startsWith("/ingresar"));
}

try {
  const context = await browser.newContext({ viewport: { width: 1280, height: 860 }, acceptDownloads: true });
  const page = await context.newPage();
  page.on("console", (message) => {
    if (message.type() === "error" && !/status of 40[139]/.test(message.text())) problems.push(message.text());
  });
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));

  await page.goto(`${BASE}/ingresar`);
  await page.evaluate(
    async (input) => {
      await fetch("/api/v1/me");
      const csrf = decodeURIComponent(document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1] ?? "");
      const response = await fetch("/api/v1/onboarding/businesses", {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": csrf },
        body: JSON.stringify(input),
      });
      if (!response.ok) throw new Error(`registration answered ${response.status}`);
    },
    {
      tradeName: `Ferretería Color ${suffix}`,
      districtCode: "050101",
      categoryCodes: ["hardware-store"],
      ownerFirstNames: "Carmen Rosa",
      ownerPaternalSurname: "Flores",
      ownerMaternalSurname: "Paredes",
      phone,
      password,
    },
  );
  await signIn(page);

  const menu = page.getByRole("navigation", { name: "Principal" });
  await menu.getByRole("link", { name: "Vender" }).waitFor();
  check("the side menu shows the daily work", await menu.getByRole("link", { name: "Productos" }).isVisible());

  await page.keyboard.press("Control+k");
  const search = page.getByRole("dialog", { name: "Buscar o ir a" });
  await search.getByRole("combobox", { name: "Buscar" }).fill("caja");
  await page.keyboard.press("Enter");
  await page.waitForURL(/\/caja$/);
  check("Ctrl+K takes you to a screen by name", true);
  await menu.getByRole("link", { name: "Caja" }).waitFor();

  await page.keyboard.press("Control+k");
  await search.getByRole("combobox", { name: "Buscar" }).fill("tema oscuro");
  await page.keyboard.press("Enter");
  check("the palette switches to dark", (await page.evaluate(() => document.documentElement.dataset.theme)) === "dark");
  await page.getByRole("radio", { name: "Claro" }).first().click();

  await menu.getByRole("link", { name: "Ajustes" }).click();
  await page.getByRole("heading", { name: "Ajustes" }).waitFor();
  check("a new business starts with the platform color", (await page.getByRole("radio", { name: "Original" }).getAttribute("aria-checked")) === "true");
  await page.getByRole("radio", { name: "Azul" }).click();
  await page.getByText("Guardado").waitFor();
  check("choosing a color paints it at once", (await accentHue(page)) === "258");
  await page.screenshot({ path: shots + "170-appearance-blue.png" });
  const [download] = await Promise.all([page.waitForEvent("download"), page.getByRole("link", { name: "Descargar todos mis datos" }).click()]);
  check("the owner downloads every record in one file", download.suggestedFilename().startsWith("datos-del-negocio-") && download.suggestedFilename().endsWith(".zip"));

  await page.reload();
  await page.getByRole("radio", { name: "Azul" }).waitFor();
  check("the color stays after reloading", (await page.getByRole("radio", { name: "Azul" }).getAttribute("aria-checked")) === "true");
  check("the color paints before the business loads", (await accentHue(page)) === "258");

  const fresh = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true, colorScheme: "dark" });
  const small = await fresh.newPage();
  small.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));
  await signIn(small);
  await small.getByRole("button", { name: "Más" }).click();
  await small.getByRole("dialog", { name: "Todo el menú" }).getByRole("link", { name: "Ajustes" }).click();
  await small.getByRole("radio", { name: "Azul" }).waitFor();
  check("another device gets the business color", (await accentHue(small)) === "258");
  check("settings fit on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "171-appearance-phone-dark.png", fullPage: true });
  await small.getByRole("link", { name: "Productos" }).click();
  await small.waitForURL(/\/productos$/);
  check("the bottom bar moves between screens", true);
  await fresh.close();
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
