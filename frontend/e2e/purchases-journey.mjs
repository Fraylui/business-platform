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
    tradeName: `Bodega Compras ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `94${suffix}`,
    password: "lo que llega se registra",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const milk = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT", name: "Leche Gloria", unit: "UNIT", tracking: "NONE", requiresPrescription: false,
    presentations: [{ name: "Lata", factor: 1000, priceCents: 500 }, { name: "Caja x12", factor: 12000, priceCents: 5500 }],
  });
  await api(page, "POST", `${business}/stock-movements`, { productId: milk.id, branchId: branch, action: "OPENING", quantity: 12000, totalCostCents: 4800 });

  await page.goto(`${BASE}/compras`);
  await page.getByText("Aún no registras compras").waitFor();
  check("an empty purchases screen explains what to do", true);
  const sheet = page.getByRole("dialog", { name: "Nueva compra" });
  await page.getByRole("button", { name: "Nueva compra" }).click();
  await sheet.getByRole("button", { name: "+ Nuevo proveedor" }).click();
  await sheet.getByLabel("Razón social").fill("Distribuidora Andina S.A.C.");
  await sheet.getByLabel("Nombre comercial (opcional)").fill("Andina");
  await sheet.getByLabel("Días de crédito (opcional)").fill("15");
  await sheet.getByRole("button", { name: "Guardar proveedor" }).click();
  await sheet.getByText("Andina (Distribuidora Andina S.A.C.)").waitFor();
  check("a new supplier is added without leaving the purchase", true);

  await sheet.getByRole("button", { name: "Factura" }).click();
  await sheet.getByLabel("Serie").fill("f001");
  await sheet.getByLabel("Número").fill("123");
  await sheet.getByLabel("Buscar un producto para agregar a la compra").fill("leche");
  await sheet.getByRole("button", { name: /Leche Gloria/ }).click();
  await sheet.getByLabel("Cantidad (Caja x12)").fill("2");
  await sheet.getByLabel("Costo total (S/)").fill("108");
  await sheet.getByText(/Cada lata cuesta ahora/).waitFor();
  check("the new cost of each unit is shown with its margin", await sheet.getByText("(10 % de margen)", { exact: false }).isVisible());
  await sheet.getByLabel(/Cambiar precio de lata/).check();
  check("the price that keeps the margin is suggested", (await sheet.getByLabel("Nuevo precio (S/)").inputValue()) === "5.70");
  await sheet.getByLabel("Pagado ahora").fill("50");
  check("what stays owed is shown", await sheet.getByText("Queda por pagar S/ 58.00").isVisible());
  check("the due date follows the supplier's credit days", (await sheet.getByLabel("Pagar hasta").inputValue()).length === 10);
  await page.screenshot({ path: shots + "110-purchase-form.png", fullPage: true });
  await sheet.getByRole("button", { name: "Registrar compra" }).click();

  const card = page.getByRole("dialog", { name: "Compra", exact: true });
  await card.getByText("Pagó S/ 50.00, debe S/ 58.00").waitFor();
  check("the purchase is registered with what is still owed", await card.getByRole("heading", { name: "CP-00000001" }).isVisible());
  const product = await api(page, "GET", `${business}/products/${milk.id}`);
  check("the purchase added the stock", product.stock === 36000, String(product.stock));
  check("the accepted price was saved", product.presentations[0].priceCents === 570, String(product.presentations[0].priceCents));
  await card.getByRole("button", { name: "Cerrar" }).click();

  await page.getByRole("tab", { name: "Por pagar" }).click();
  await page.getByText("Debes en total").waitFor();
  check("debts show when they are due", await page.getByText(/Vence en 15 días/).isVisible());
  await page.screenshot({ path: shots + "111-payables.png", fullPage: true });
  await page.getByRole("button", { name: /Andina/ }).click();
  await card.getByRole("button", { name: "Registrar pago" }).click();
  await card.getByRole("form", { name: "Registrar pago al proveedor" }).getByRole("button", { name: "Registrar pago" }).click();
  await page.getByText("Compra pagada").waitFor();
  check("a supplier debt can be paid", true);
  await card.getByRole("button", { name: "Cerrar" }).click();
  await page.getByText("No le debes nada a ningún proveedor.").waitFor();
  check("a paid debt leaves the list", true);

  await page.getByRole("tab", { name: "Proveedores" }).click();
  await page.getByText("15 días de crédito", { exact: false }).waitFor();
  check("suppliers are listed with their credit days", true);
  await context.close();

  const phone = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
  const small = await phone.newPage();
  await small.goto(`${BASE}/ingresar`);
  await small.getByLabel("Celular").fill(`94${suffix}`);
  await small.getByLabel("Contraseña", { exact: true }).fill("lo que llega se registra");
  await small.getByRole("button", { name: "Ingresar", exact: true }).click();
  // The owner starts on the day's overview and goes to the counter from there.
  await small.getByRole("link", { name: "Ir a vender" }).click();
  await small.getByLabel(/^Buscar/).waitFor();
  await small.getByRole("button", { name: "Más" }).click();
  await small.getByRole("link", { name: "Compras" }).click();
  await small.getByRole("heading", { name: "Compras" }).waitFor();
  check("phones reach purchases from the menu", true);
  check("the purchases screen fits on a phone", (await overflow(small)) <= 0);
  await small.getByRole("button", { name: "Nueva compra" }).click();
  await small.getByRole("dialog", { name: "Nueva compra" }).getByText("Comprobante", { exact: true }).waitFor();
  check("the purchase form fits on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "112-purchase-phone.png", fullPage: true });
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
