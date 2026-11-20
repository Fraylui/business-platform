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
const seen = (locator) => locator.locator("visible=true").first();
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
    tradeName: `Tienda Separados ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `92${suffix}`,
    password: "lo separado no se vende",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const shirt = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT", name: "Polo Pima", unit: "UNIT", tracking: "NONE", requiresPrescription: false,
    presentations: [{ name: "Unidad", factor: 1000, priceCents: 3000 }],
  });
  const presentationId = (await api(page, "GET", `${business}/products/${shirt.id}`)).presentations[0].id;
  await api(page, "POST", `${business}/stock-movements`, { productId: shirt.id, branchId: branch, action: "OPENING", quantity: 5000, totalCostCents: 7500 });
  await api(page, "PUT", `${business}/sale-settings`, { allowSaleWithoutStock: false, defaultPaymentMethod: "CASH" });
  const stock = async () => (await api(page, "GET", `${business}/products/${shirt.id}`)).stock;

  await page.goto(`${BASE}/`);
  await page.getByLabel(/^Buscar/).fill("polo");
  await page.getByRole("button", { name: /Agregar Polo Pima/ }).click();
  await page.getByRole("button", { name: /Agregar Polo Pima/ }).click();
  await seen(page.getByRole("button", { name: "Separar", exact: true })).click();
  const form = page.getByRole("dialog", { name: "Separar" });
  await form.getByLabel("Nombres").fill("Juana");
  await form.getByLabel("Apellido paterno (opcional)").fill("Mendoza");
  await form.getByLabel("Adelanto (S/)").fill("20");
  check("the form shows what is left to pay", await form.getByText("Queda por pagar S/ 40.00").isVisible());
  check("the due date comes a month ahead", (await form.getByLabel("Recoger hasta").inputValue()).length === 10);
  await page.screenshot({ path: shots + "130-hold-form.png", fullPage: true });
  await form.getByRole("button", { name: "Separar", exact: true }).click();
  await page.getByText(/Separado SP-00000001 para Juana Mendoza/).waitFor();
  check("holding tells what is left to pay", await page.getByText(/Juana Mendoza\. Queda por pagar S\/ 40.00/).isVisible());
  check("held goods leave the shelf", (await stock()) === 3000, String(await stock()));
  let refused = "";
  try {
    await api(page, "POST", `${business}/sales`, { branchId: branch, payment: { method: "CASH" }, lines: [{ productId: shirt.id, presentationId, quantity: 4000, seenPriceCents: 3000 }] });
  } catch (error) {
    refused = String(error);
  }
  check("held goods cannot be sold to someone else", refused.includes("INSUFFICIENT_STOCK"), refused.slice(0, 120));

  await page.goto(`${BASE}/separados`);
  await page.getByText("1 separado abierto").waitFor();
  check("the list shows what is still owed", await page.getByText("S/ 40.00").first().isVisible());
  await page.getByRole("button", { name: /Juana Mendoza/ }).click();
  const card = page.getByRole("dialog", { name: "Separado SP-00000001" });
  await card.getByText("Falta S/ 40.00").waitFor();
  check("the card shows the products held", await card.getByText("2 × Polo Pima").isVisible());
  await card.getByRole("button", { name: "Registrar abono" }).click();
  const pay = card.getByRole("form", { name: "Registrar abono" });
  await pay.getByRole("button", { name: "Todo" }).click();
  await pay.getByRole("button", { name: "Yape" }).click();
  await pay.getByRole("button", { name: "Registrar abono" }).click();
  await card.getByText("Pagado completo").waitFor();
  check("a paid layaway can be delivered", await card.getByRole("button", { name: "Entregar" }).isVisible());
  await page.screenshot({ path: shots + "131-layaway-paid.png", fullPage: true });
  await card.getByRole("button", { name: "Entregar" }).click();
  await card.getByText(/Entregado como venta CI-00000001/).waitFor();
  check("delivery is recorded as a sale", true);
  check("delivering does not take the goods twice", (await stock()) === 3000, String(await stock()));
  await card.getByRole("button", { name: "Cerrar" }).click();
  await page.getByText("No hay separados por entregar.").waitFor();
  check("a delivered layaway moves to the closed list", await page.getByText("Entregados y cancelados").isVisible());
  check("the navigation fits on a laptop", (await overflow(page)) <= 0);
  await page.screenshot({ path: shots + "133-layaways-list.png" });

  await api(page, "POST", `${business}/layaways`, {
    branchId: branch,
    customer: { firstNames: "Pedro" },
    dueOn: new Date(Date.now() + 5 * 86_400_000).toISOString().slice(0, 10),
    lines: [{ productId: shirt.id, presentationId, quantity: 1000, seenPriceCents: 3000 }],
    payment: { method: "CASH", amountCents: 1000 },
  });
  await page.reload();
  await page.getByRole("button", { name: /Pedro/ }).click();
  const second = page.getByRole("dialog", { name: "Separado SP-00000002" });
  await second.getByRole("button", { name: "Cancelar separado" }).click();
  const cancel = second.getByRole("form", { name: "Cancelar separado" });
  check("cancelling gives back everything by default", (await cancel.getByLabel("Se devuelve (S/)").inputValue()) === "10.00");
  await cancel.getByLabel("¿Por qué se cancela?").fill("Ya no lo quiere");
  await cancel.getByRole("button", { name: "Cancelar separado" }).click();
  await second.getByText(/Se devolvió S\/ 10.00 por Efectivo/).waitFor();
  check("a cancelled layaway puts the goods back", (await stock()) === 3000, String(await stock()));
  await context.close();

  const phone = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
  const small = await phone.newPage();
  await small.goto(`${BASE}/ingresar`);
  await small.getByLabel("Celular").fill(`92${suffix}`);
  await small.getByLabel("Contraseña", { exact: true }).fill("lo separado no se vende");
  await small.getByRole("button", { name: "Ingresar", exact: true }).click();
  // The owner starts on the day's overview and goes to the counter from there.
  await small.getByRole("link", { name: "Ir a vender" }).click();
  await small.getByLabel(/^Buscar/).waitFor();
  await small.getByRole("button", { name: "Más" }).click();
  await small.getByRole("link", { name: "Separados" }).click();
  await small.getByRole("heading", { name: "Separados" }).waitFor();
  await small.getByText("Entregados y cancelados").waitFor();
  check("phones reach layaways from the menu", true);
  check("the layaways screen fits on a phone", (await overflow(small)) <= 0);
  await small.getByRole("button", { name: /Juana Mendoza/ }).click();
  await small.getByRole("dialog", { name: "Separado SP-00000001" }).getByText(/Entregado como venta/).waitFor();
  check("the layaway card fits on a phone", (await overflow(small)) <= 0);
  await small.waitForTimeout(450);
  await small.screenshot({ path: shots + "132-layaway-phone.png", fullPage: true });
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
