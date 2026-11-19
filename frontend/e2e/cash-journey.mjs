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
const overflow = (page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
const dialog = (page) => page.getByRole("dialog");
const money = (page) => page.getByRole("region", { name: /Efectivo de hoy|Caja abierta/ });

/** Same calls the screens make, so the journey starts from a business that already sold. */
async function api(page, method, path, body) {
  return page.evaluate(
    async ({ method, path, body }) => {
      const csrf = () => document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1];
      if (!csrf()) await fetch("/api/v1/me");
      const response = await fetch(`/api/v1${path}`, {
        method,
        headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": decodeURIComponent(csrf() ?? ""), "Idempotency-Key": crypto.randomUUID() },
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
  const context = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });
  const page = await context.newPage();
  page.on("console", (message) => {
    if (message.type() === "error" && !/status of 40[139]/.test(message.text()) && !(rejectionExpected && /status of 422/.test(message.text()))) problems.push(message.text());
  });
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));

  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: `Bodega Caja ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `97${suffix}`,
    password: "el dinero siempre cuadra",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const bread = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT", name: "Pan francés", unit: "UNIT", tracking: "NONE", requiresPrescription: false,
    presentations: [{ name: "Unidad", factor: 1000, priceCents: 1000 }],
  });
  const presentationId = (await api(page, "GET", `${business}/products/${bread.id}`)).presentations[0].id;
  await api(page, "POST", `${business}/stock-movements`, { productId: bread.id, branchId: branch, action: "OPENING", quantity: 50000 });
  const sell = (payment) =>
    api(page, "POST", `${business}/sales`, { branchId: branch, payment, lines: [{ productId: bread.id, presentationId, quantity: 1000, seenPriceCents: 1000 }] });

  await page.goto(`${BASE}/caja`);
  await page.getByRole("heading", { name: "Caja" }).waitFor();
  await page.getByText("Solo ingresos").waitFor();
  check("a new branch starts with income only", true);
  check("the cash screen fits on a phone", (await overflow(page)) <= 0);

  await page.getByRole("button", { name: "Ajustes de venta" }).click();
  await dialog(page).getByLabel(/Vender aunque el sistema no tenga stock/).uncheck();
  await dialog(page).getByRole("button", { name: "Yape", exact: true }).click();
  await dialog(page).getByRole("button", { name: "Guardar" }).click();
  await page.getByText("Ajustes de venta guardados").waitFor();
  await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT", name: "Leche Gloria", unit: "UNIT", tracking: "NONE", requiresPrescription: false,
    presentations: [{ name: "Lata", factor: 1000, priceCents: 450 }],
  });
  await page.goto(`${BASE}/`);
  await page.getByLabel(/^Buscar/).fill("gloria");
  await page.getByText("Sin stock registrado").waitFor();
  check("the owner can block selling without stock", (await page.getByRole("button", { name: /Agregar Leche Gloria/ }).count()) === 0);
  await page.getByLabel(/^Buscar/).fill("pan");
  await page.getByRole("button", { name: /Agregar Pan francés/ }).click();
  await page.getByRole("button", { name: "Cobrar", exact: true }).click();
  check("the chosen payment comes selected", (await dialog(page).getByRole("radio", { name: "Yape" }).getAttribute("aria-checked")) === "true");
  await dialog(page).getByRole("button", { name: "Vaciar" }).click();
  await page.goto(`${BASE}/caja`);
  await page.getByText("Solo ingresos").waitFor();

  await page.getByRole("button", { name: "Sencillo inicial" }).click();
  await dialog(page).getByLabel("¿Con cuánto sencillo empiezas?").fill("50");
  await dialog(page).getByRole("button", { name: "Guardar" }).click();
  await money(page).getByText("S/ 50.00").first().waitFor();

  await page.getByRole("button", { name: "Anotar gasto" }).click();
  await dialog(page).getByLabel("¿Cuánto se gastó?").fill("5");
  await dialog(page).getByRole("button", { name: "Anotar gasto" }).click();
  check("an expense needs a reason", await dialog(page).getByText("Escribe el motivo.").isVisible());
  await dialog(page).getByLabel("¿En qué se gastó?").fill("Bolsas");
  await dialog(page).getByRole("button", { name: "Anotar gasto" }).click();
  await money(page).getByText("S/ 45.00").first().waitFor();
  check("expected cash is float minus expenses", true);

  await sell({ method: "CASH" });
  await sell({ method: "YAPE" });
  await page.reload();
  await money(page).getByText("S/ 55.00").first().waitFor();
  check("cash sales add to what should be in the drawer", true);
  check("sales are shown by payment method", await page.getByRole("region", { name: "Ventas por medio de pago" }).getByText("S/ 20.00").isVisible());

  await page.getByRole("button", { name: "Contar efectivo" }).click();
  await dialog(page).getByLabel("¿Cuánto efectivo hay?").fill("50");
  await dialog(page).getByRole("button", { name: "Guardar conteo" }).click();
  await page.getByText("Falta S/ 5.00").first().waitFor();
  check("a count shows how much is missing", true);
  await page.screenshot({ path: shots + "90-cash-income-only.png", fullPage: true });

  const wallets = page.getByRole("region", { name: "Pagos por confirmar" });
  check("an unconfirmed Yape waits for review", await wallets.getByText("Yape · CI-00000002").isVisible());
  await wallets.getByRole("button", { name: "Llegó", exact: true }).click();
  await wallets.waitFor({ state: "detached" });
  check("a reviewed payment leaves the list", true);

  await page.getByRole("button", { name: "Cambiar modo" }).click();
  await dialog(page).getByText("Caja compartida").click();
  await dialog(page).getByRole("button", { name: "Usar caja compartida" }).click();
  await page.getByText("No tienes una caja abierta.").waitFor();
  check("the owner can switch to a shared register", true);

  await page.goto(`${BASE}/`);
  await page.getByText("Abre la caja para poder cobrar.").waitFor();
  check("the counter asks to open the register", true);
  await page.goto(`${BASE}/caja`);

  await page.getByRole("button", { name: "Abrir caja" }).click();
  await dialog(page).getByLabel("¿Con cuánto sencillo empiezas?").fill("100");
  await dialog(page).getByRole("button", { name: "Abrir caja" }).click();
  await money(page).getByText("S/ 100.00").first().waitFor();
  check("a register opens with its float", await page.getByText(/abierta$/).first().isVisible());

  await page.getByRole("button", { name: "Ingreso" }).click();
  await dialog(page).getByLabel("¿Cuánto entra?").fill("20");
  await dialog(page).getByLabel("¿Por qué entra?").fill("Cambio del banco");
  await dialog(page).getByRole("button", { name: "Registrar ingreso" }).click();
  await money(page).getByText("S/ 120.00").first().waitFor();

  await page.getByRole("button", { name: "Retiro" }).click();
  await dialog(page).getByLabel("¿Cuánto sale?").fill("500");
  await dialog(page).getByLabel("¿Por qué sale?").fill("Pago a proveedor");
  await dialog(page).getByRole("button", { name: "Registrar retiro" }).click();
  await dialog(page).getByText("No hay suficiente efectivo en la caja para este retiro.").waitFor();
  check("a withdrawal cannot take more than there is", true);
  await dialog(page).getByLabel("¿Cuánto sale?").fill("10");
  await dialog(page).getByRole("button", { name: "Registrar retiro" }).click();
  await money(page).getByText("S/ 110.00").first().waitFor();
  check("cash in and out change what should be there", true);
  await page.screenshot({ path: shots + "91-cash-open.png", fullPage: true });

  await page.getByRole("button", { name: "Cerrar caja" }).click();
  await dialog(page).getByLabel(/¿Cuánto hay\?/).fill("108");
  rejectionExpected = true;
  await dialog(page).getByRole("button", { name: "Cerrar caja" }).click();
  await dialog(page).getByText("Explica por qué el dinero contado no coincide.").waitFor();
  rejectionExpected = false;
  check("a difference must be explained", true);
  await dialog(page).getByLabel("Explica por qué no cuadra").fill("Vuelto mal dado");
  await dialog(page).getByRole("button", { name: "Cerrar caja" }).click();
  await page.getByText("Falta S/ 2.00").waitFor();
  check("closing shows expected, counted and the difference", await page.getByText("Debía haber").isVisible());
  await page.screenshot({ path: shots + "92-cash-closed.png", fullPage: true });
  check("the closed register fits on a phone", (await overflow(page)) <= 0);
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
