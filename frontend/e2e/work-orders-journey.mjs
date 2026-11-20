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
    tradeName: `Taller ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["vehicle-workshop"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `95${suffix}`,
    password: "solo lo que el cliente aprueba",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  await api(page, "POST", `${business}/products`, {
    kind: "SERVICE", name: "Cambio de aceite", unit: "UNIT", tracking: "NONE", requiresPrescription: false,
    presentations: [{ name: "Servicio", factor: 1000, priceCents: 3000 }],
  });
  const oil = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT", name: "Aceite 20W50", unit: "UNIT", tracking: "NONE", requiresPrescription: false,
    presentations: [{ name: "Botella", factor: 1000, priceCents: 4000 }],
  });
  await api(page, "POST", `${business}/stock-movements`, { productId: oil.id, branchId: branch, action: "OPENING", quantity: 10000, totalCostCents: 25000 });
  const stock = async () => (await api(page, "GET", `${business}/products/${oil.id}`)).stock;

  await page.goto(`${BASE}/ordenes`);
  await page.getByText("Aún no hay órdenes").waitFor();
  check("an empty list says what to do", true);
  await page.getByRole("button", { name: "Recibir" }).click();
  const receive = page.getByRole("form", { name: "Recibir" });
  await receive.getByLabel("Nombres").fill("Pedro");
  await receive.getByLabel("Apellido (opcional)").fill("Huamán");
  await receive.getByLabel("Celular (opcional)").fill("987654321");
  await receive.getByLabel("¿Qué es?").fill("Moto Honda CB190");
  await receive.getByLabel("Placa (opcional)").fill("1234-AB");
  await receive.getByLabel("Kilometraje (opcional)").fill("15000");
  await receive.getByLabel("Cómo llega (opcional)").fill("Rayón en el tanque");
  await receive.getByLabel("¿Qué pide el cliente?").fill("Cambio de aceite y revisar frenos");
  await page.screenshot({ path: shots + "150-receive.png", fullPage: true });
  await receive.getByRole("button", { name: "Recibir" }).click();
  const card = page.getByRole("dialog", { name: "Orden OT-00000001" });
  await card.getByRole("region", { name: "Lo recibido" }).getByText("Pide: Cambio de aceite y revisar frenos").waitFor();
  check("receiving opens the new order", await card.getByRole("region", { name: "Lo recibido" }).getByText("Rayón en el tanque", { exact: false }).isVisible());

  await card.getByRole("button", { name: "Agregar trabajo o repuesto" }).click();
  await card.getByPlaceholder("Buscar trabajo o repuesto").fill("aceite");
  await card.getByRole("button", { name: /Cambio de aceite/ }).click();
  await card.getByRole("button", { name: "Agregar al presupuesto" }).click();
  await card.getByText("Por aprobar").first().waitFor();
  await card.getByRole("button", { name: "Agregar", exact: true }).click();
  await card.getByPlaceholder("Buscar trabajo o repuesto").fill("20W50");
  await card.getByRole("button", { name: /Aceite 20W50/ }).click();
  await card.getByRole("button", { name: "Agregar al presupuesto" }).click();
  await card.getByText("1 × Aceite 20W50").waitFor();
  check("jobs and parts are quoted without touching stock", (await stock()) === 10000, String(await stock()));
  const quoteLink = await card.getByRole("link", { name: "Enviar presupuesto por WhatsApp" }).getAttribute("href");
  check("the quote can be sent by WhatsApp", Boolean(quoteLink?.startsWith("https://wa.me/51987654321")) && decodeURIComponent(quoteLink ?? "").includes("Total: S/ 70.00"));

  await card.getByRole("button", { name: "Registrar respuesta del cliente" }).click();
  const answer = card.getByRole("form", { name: "Respuesta del cliente" });
  await answer.getByRole("button", { name: "WhatsApp" }).click();
  await answer.getByRole("button", { name: "Guardar respuesta" }).click();
  await card.getByText("Aprobado · WhatsApp").first().waitFor();
  check("the approval keeps how the customer answered", true);
  await card.getByRole("button", { name: "Empezar trabajo" }).click();
  await card.getByRole("button", { name: "Marcar como listo" }).click();
  await card.getByRole("button", { name: "Cobrar y entregar" }).waitFor();
  check("a ready order offers to tell the customer", await card.getByRole("link", { name: "Avisar que está listo" }).isVisible());
  await page.screenshot({ path: shots + "151-order-ready.png", fullPage: true });
  await card.getByRole("button", { name: "Cobrar y entregar" }).click();
  await card.getByRole("button", { name: "Cobrar S/ 70.00" }).click();
  await card.getByText("Entregado y cobrado en la venta CI-00000001.").waitFor();
  check("only what was approved is charged as a sale", true);
  check("parts leave stock when charged", (await stock()) === 9000, String(await stock()));
  await card.getByRole("button", { name: "Cerrar" }).click();
  await page.getByText("No hay órdenes por atender.").waitFor();
  check("a delivered order moves to the closed list", await page.getByText("Entregadas y canceladas").isVisible());
  check("the screen fits on a laptop", (await overflow(page)) <= 0);
  await context.close();

  const phone = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
  const small = await phone.newPage();
  await small.goto(`${BASE}/ingresar`);
  await small.getByLabel("Celular").fill(`95${suffix}`);
  await small.getByLabel("Contraseña", { exact: true }).fill("solo lo que el cliente aprueba");
  await small.getByRole("button", { name: "Ingresar", exact: true }).click();
  // The owner starts on the day's overview and goes to the counter from there.
  await small.getByRole("link", { name: "Ir a vender" }).click();
  await small.getByLabel(/^Buscar/).waitFor();
  await small.getByRole("button", { name: "Más" }).click();
  await small.getByRole("link", { name: "Órdenes de trabajo" }).click();
  await small.getByText("Entregadas y canceladas").waitFor();
  check("phones reach work orders from the menu", true);
  check("the list fits on a phone", (await overflow(small)) <= 0);
  await small.getByRole("button", { name: "Recibir" }).click();
  await small.getByRole("form", { name: "Recibir" }).getByLabel("¿Qué es?").waitFor();
  check("the reception form fits on a phone", (await overflow(small)) <= 0);
  await small.waitForTimeout(450);
  await small.screenshot({ path: shots + "152-receive-phone.png", fullPage: true });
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
