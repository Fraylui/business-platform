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
const dialog = (page) => page.getByRole("dialog");
const seen = (locator) => locator.locator("visible=true").first();

async function open(width, height) {
  const context = await browser.newContext({ viewport: { width, height }, hasTouch: width < 900, isMobile: width < 700 });
  const page = await context.newPage();
  page.on("console", (message) => {
    if (message.type() === "error" && !/status of 40[139]/.test(message.text())) problems.push(message.text());
  });
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));
  return { context, page };
}

/** Prepares a mixed business through the same API the product screens use. */
async function prepare(page) {
  return page.evaluate(async (suffixValue) => {
    const csrf = () => document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1];
    const call = async (method, path, body) => {
      if (!csrf()) await fetch("/api/v1/me");
      const response = await fetch(`/api/v1${path}`, {
        method,
        headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": decodeURIComponent(csrf() ?? ""), "Idempotency-Key": crypto.randomUUID() },
        body: body ? JSON.stringify(body) : undefined,
      });
      if (!response.ok) throw new Error(`${method} ${path} answered ${response.status}: ${await response.text()}`);
      const text = await response.text();
      return text ? JSON.parse(text) : null;
    };
    const registered = await call("POST", "/onboarding/businesses", {
      tradeName: `Bazar Central ${suffixValue}`,
      districtCode: "050101",
      categoryCodes: ["variety-store", "pharmacy", "phone-store", "motorcycle-parts"],
      ownerFirstNames: "Rosa Elena",
      ownerPaternalSurname: "Quispe",
      ownerMaternalSurname: "Huamán",
      phone: `96${suffixValue}`,
      password: "cada venta queda registrada",
    });
    const business = `/businesses/${registered.businessId}`;
    const branch = (await call("GET", `${business}/branches`))[0].id;
    const product = (fields) => call("POST", `${business}/products`, { kind: "PRODUCT", unit: "UNIT", tracking: "NONE", requiresPrescription: false, ...fields });
    const stock = (productId, fields) => call("POST", `${business}/stock-movements`, { productId, branchId: branch, action: "OPENING", ...fields });

    const aspirin = await product({
      name: "Aspirina 100 mg",
      lineName: "Botica",
      presentations: [{ name: "Pastilla", factor: 1000, priceCents: 100 }, { name: "Blíster", factor: 10000, priceCents: 800 }],
    });
    await stock(aspirin.id, { quantity: 50000 });
    const rice = await product({ name: "Arroz superior", lineName: "Abarrotes", unit: "KILOGRAM", presentations: [{ name: "Kilo", factor: 1000, priceCents: 400 }] });
    await stock(rice.id, { quantity: 10000 });
    const toy = await product({ name: "Peluche oso", lineName: "Regalos", presentations: [{ name: "Unidad", factor: 1000, priceCents: 2500, barcode: `775${suffixValue}` }] });
    await stock(toy.id, { quantity: 5000 });
    const phone = await product({ name: "Celular A15", brand: "Samsung", tracking: "SERIAL", serialKind: "GENERIC", warrantyMonths: 12, presentations: [{ name: "Unidad", factor: 1000, priceCents: 59900 }] });
    await stock(phone.id, { quantity: 1000, serials: ["SERIE-001"] });
    const antibiotic = await product({ name: "Amoxicilina 500 mg", lineName: "Botica", requiresPrescription: true, presentations: [{ name: "Cápsula", factor: 1000, priceCents: 200 }] });
    await stock(antibiotic.id, { quantity: 20000 });
    const controlled = await product({ name: "Clonazepam 2 mg", lineName: "Botica", controlled: true, presentations: [{ name: "Tableta", factor: 1000, priceCents: 150 }] });
    await stock(controlled.id, { quantity: 10000 });
    await call("PUT", `${business}/products/${controlled.id}/alternatives`, { productIds: [aspirin.id] });
    await product({ name: "Bujía", brand: "NGK", lineName: "Motos", compatibility: "Pulsar 180", presentations: [{ name: "Unidad", factor: 1000, priceCents: 1800 }] });
    const gloria = await product({ name: "Leche Gloria", lineName: "Abarrotes", presentations: [{ name: "Lata", factor: 1000, priceCents: 450 }] });
    const laive = await product({ name: "Leche Laive", lineName: "Abarrotes", presentations: [{ name: "Lata", factor: 1000, priceCents: 430 }] });
    await stock(laive.id, { quantity: 6000 });
    await call("PUT", `${business}/products/${gloria.id}/alternatives`, { productIds: [laive.id] });
    const expired = await product({ name: "Jarabe vencido", lineName: "Botica", tracking: "LOT", presentations: [{ name: "Frasco", factor: 1000, priceCents: 1200 }] });
    await stock(expired.id, { quantity: 2000, expiresOn: "2020-01-01" });
    await call("POST", `${business}/products`, { kind: "SERVICE", name: "Cambio de aceite", unit: "UNIT", tracking: "NONE", requiresPrescription: false, presentations: [{ name: "Servicio", factor: 1000, priceCents: 1500 }] });
    return { business, branch };
  }, suffix);
}

try {
  const { context, page } = await open(360, 740);
  await page.goto(`${BASE}/ingresar`);
  const { business } = await prepare(page);

  await page.goto(`${BASE}/`);
  await page.getByRole("heading", { name: "Tus productos" }).waitFor();
  check("the counter loads the real products", await page.getByText("Aspirina 100 mg").first().isVisible());
  check("phone counter has no sideways scroll", (await overflow(page)) <= 0);
  await page.screenshot({ path: shots + "80-counter-phone.png" });

  await page.getByLabel(/^Buscar/).fill("pulsar 180");
  await page.getByRole("heading", { name: "1 resultado" }).waitFor();
  check("a motorcycle model finds what fits it", await page.getByText("Para Pulsar 180").isVisible());
  await page.getByLabel(/^Buscar/).fill("gloria");
  await page.getByRole("button", { name: /Agregar Leche Gloria/ }).click();
  await page.getByRole("button", { name: "Ver venta. 1 productos, total S/ 4.50" }).waitFor();
  check("a plain product without stock can be sold with a warning", await page.getByText("Vendido sin stock: quedará por regularizar.").isVisible());
  await page.getByRole("button", { name: /^Ver venta/ }).click();
  check("the sale marks what must be regularized", await dialog(page).getByText("Quedará por regularizar").isVisible());
  await dialog(page).getByRole("button", { name: "Vaciar" }).click();
  await dialog(page).getByRole("button", { name: "Cerrar" }).click();

  await page.getByLabel(/^Buscar/).fill("jarabe");
  await page.getByText("Vencido", { exact: true }).waitFor();
  check("an expired product cannot be added", (await page.getByRole("button", { name: /Agregar Jarabe/ }).count()) === 0);

  await page.getByLabel(/^Buscar/).fill("clonazepam");
  await page.getByText("Controlado: venta bloqueada").waitFor();
  check("a controlled medicine cannot be added", (await page.getByRole("button", { name: /Agregar Clonazepam/ }).count()) === 0);
  check("a controlled medicine offers what can be sold instead", await page.locator("p", { hasText: "En su lugar:" }).getByRole("button", { name: "Aspirina 100 mg", exact: true }).isVisible());
  await page.screenshot({ path: shots + "88-controlled-phone.png" });

  await page.getByLabel(/^Buscar/).fill("aspirina");
  await page.getByRole("button", { name: /Agregar Aspirina 100 mg, Blíster/ }).click();
  await page.getByRole("button", { name: "Cobrar", exact: true }).click();
  check("the usual payment comes selected", (await dialog(page).getByRole("radio", { name: "Efectivo" }).getAttribute("aria-checked")) === "true");
  await page.waitForTimeout(450);
  await page.screenshot({ path: shots + "81-checkout-phone.png" });
  await dialog(page).getByRole("button", { name: "S/ 10", exact: true }).click();
  check("change is shown before charging", await dialog(page).getByText("S/ 2.00").first().isVisible());
  await dialog(page).getByRole("button", { name: /^Cobrar/ }).click();
  await seen(page.getByText("Dar de vuelto")).waitFor();
  check("a cash sale shows the change to give", await seen(page.getByText("CI-00000001")).isVisible());
  check("every ticket can be printed", await seen(page.getByRole("button", { name: "Imprimir" })).isVisible());
  check("every ticket can be shared", await seen(page.getByRole("button", { name: "Compartir" })).isVisible());
  check("no phone number is requested", (await page.getByRole("textbox", { name: /Celular/ }).count()) === 0);
  await page.waitForTimeout(3400);
  await page.screenshot({ path: shots + "82-done-phone.png" });

  await page.getByLabel(/^Buscar/).fill("arroz");
  await page.getByRole("button", { name: /Agregar Arroz superior/ }).click();
  await dialog(page).getByRole("button", { name: "0.25 kg" }).click();
  await dialog(page).getByRole("button", { name: /Agregar a la venta/ }).click();
  await page.getByRole("button", { name: "Ver venta. 1 productos, total S/ 1.00" }).waitFor();
  check("a quarter kilo costs a quarter of the price", true);
  check("the next sale starts by adding a product", (await page.getByText("Dar de vuelto").count()) === 0);

  await page.reload();
  await page.getByRole("button", { name: "Ver venta. 1 productos, total S/ 1.00" }).waitFor();
  check("an open sale survives a page reload", true);

  await page.getByRole("button", { name: "Cobrar", exact: true }).click();
  await dialog(page).getByRole("radio", { name: "Yape" }).click();
  await dialog(page).getByRole("button", { name: /^Cobrar/ }).click();
  await seen(page.getByText("CI-00000002")).waitFor();
  check("a wallet payment nobody confirmed is recorded", true);
  await context.close();

  const desktop = await open(1366, 820);
  await desktop.page.goto(`${BASE}/ingresar`);
  await desktop.page.getByLabel("Celular").fill(`96${suffix}`);
  await desktop.page.getByLabel("Contraseña", { exact: true }).fill("cada venta queda registrada");
  await desktop.page.getByRole("button", { name: "Ingresar", exact: true }).click();
  // The owner starts on the day's overview and goes to the counter from there.
  await desktop.page.getByRole("link", { name: "Ir a vender" }).click();
  await desktop.page.getByRole("heading", { name: "Lo que más sale", exact: true }).waitFor();
  check("what sells most appears before typing", true);
  check("every product can still be browsed", await desktop.page.getByRole("heading", { name: "Todos tus productos" }).isVisible());
  await desktop.page.screenshot({ path: shots + "83-counter-desktop.png" });

  const search = desktop.page.getByLabel(/^Buscar/);
  await search.fill(`775${suffix}`);
  await search.press("Enter");
  await desktop.page.getByLabel("Venta en curso").getByText("Peluche oso").waitFor();
  check("a scanned code adds the exact product", true);

  await search.fill("amoxicilina");
  await desktop.page.getByRole("button", { name: /Agregar Amoxicilina/ }).click();
  check("a prescription must be confirmed first", await dialog(desktop.page).getByRole("button", { name: /Agregar a la venta/ }).isDisabled());
  await dialog(desktop.page).getByLabel("Revisé la receta médica").check();
  await dialog(desktop.page).getByRole("button", { name: /Agregar a la venta/ }).click();

  await search.fill("celular");
  await desktop.page.getByRole("button", { name: /Agregar Celular A15/ }).click();
  await dialog(desktop.page).getByRole("button", { name: "SERIE-001" }).click();
  await dialog(desktop.page).getByRole("button", { name: /Agregar a la venta/ }).click();

  await search.fill("pelota chica");
  await search.press("Enter");
  await dialog(desktop.page).getByLabel("Precio por unidad").waitFor();
  check("an unknown item can be sold as a misc item", (await dialog(desktop.page).getByLabel("¿Qué vendes?").inputValue()) === "pelota chica");
  await dialog(desktop.page).getByLabel("Precio por unidad").fill("3.50");
  await dialog(desktop.page).getByRole("button", { name: "Una unidad más" }).click();
  await dialog(desktop.page).getByRole("button", { name: "Agregar · S/ 7.00" }).click();
  await desktop.page.getByLabel("Venta en curso").getByText("Producto varios").waitFor();
  check("a misc item cannot be discounted", (await desktop.page.getByRole("button", { name: "Cambiar precio de pelota chica" }).count()) === 0);

  await search.fill("cambio de aceite");
  await desktop.page.getByRole("button", { name: /Agregar Cambio de aceite/ }).click();
  await desktop.page.getByLabel("Venta en curso").getByText("Cambio de aceite").waitFor();
  check("products and services join in one sale", true);
  check("the charge button stays in view with a long sale", await desktop.page.getByRole("button", { name: /^Cobrar/ }).evaluate((button) => button.getBoundingClientRect().bottom <= window.innerHeight));
  await desktop.page.screenshot({ path: shots + "84-mixed-sale-desktop.png", fullPage: true });

  await desktop.page.keyboard.press("F8");
  const shownReceipt = desktop.page.getByLabel("Venta en curso").locator(".torn-paper");
  await shownReceipt.getByText("CONTROL INTERNO").waitFor();
  const receipt = await shownReceipt.innerText();
  check("only one ticket reaches the printer", (await desktop.page.locator("#printable-receipt").count()) === 1);
  check("the keyboard can charge the sale", receipt.includes("S/ 648.00"), receipt.replace(/\s+/g, " ").slice(0, 160));
  check("the ticket never says boleta or factura", !/boleta|factura/i.test(receipt));
  check("the ticket says it is not a tax receipt", receipt.includes("No es comprobante de pago"));
  check("desktop counter has no sideways scroll", (await overflow(desktop.page)) <= 0);
  await desktop.page.waitForTimeout(900);
  await desktop.page.screenshot({ path: shots + "85-done-desktop.png", fullPage: true });

  const sold = await desktop.page.evaluate(async (path) => {
    const response = await fetch(`/api/v1${path}/inventory/summary`);
    return response.status;
  }, business);
  check("the server keeps answering after the sales", sold === 200);

  await desktop.page.goto(`${BASE}/productos`);
  await desktop.page.getByRole("button", { name: /1 producto vendido sin registrar/ }).click();
  check("the owner sees what was sold without registering", await dialog(desktop.page).getByText("2 unidades vendidas", { exact: false }).isVisible());
  await desktop.page.screenshot({ path: shots + "86-pending-desktop.png" });
  await dialog(desktop.page).getByRole("button", { name: "Registrar", exact: true }).click();
  check("registering starts with the name sold", (await dialog(desktop.page).getByLabel("Nombre").first().inputValue()) === "pelota chica");
  await dialog(desktop.page).getByRole("button", { name: "Guardar producto" }).click();
  await desktop.page.getByText("Producto registrado").waitFor();
  const left = await desktop.page.getByRole("button", { name: /sin registrar/ }).waitFor({ state: "detached", timeout: 5000 }).then(() => true, () => false);
  check("a registered item leaves the list", left);

  await desktop.page.evaluate(async (path) => {
    const csrf = () => decodeURIComponent(document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1] ?? "");
    const send = (method, url, body) =>
      fetch(`/api/v1${url}`, { method, headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": csrf(), "Idempotency-Key": crypto.randomUUID() }, body: JSON.stringify(body) });
    const branch = (await (await fetch(`/api/v1${path}/branches`)).json())[0].id;
    const gloria = (await (await fetch(`/api/v1${path}/branches/${branch}/sale-catalog?search=gloria`)).json()).items[0];
    const response = await send("POST", `${path}/sales`, {
      branchId: branch,
      payment: { method: "CASH" },
      lines: [{ productId: gloria.id, presentationId: gloria.presentations[0].id, quantity: 1000, seenPriceCents: gloria.presentations[0].priceCents }],
    });
    if (!response.ok) throw new Error(`sale without stock answered ${response.status}: ${await response.text()}`);
  }, business);
  await desktop.page.goto(`${BASE}/ventas`);
  const summary = desktop.page.getByRole("region", { name: "Resumen del día" });
  await summary.getByText("S/ 661.50").waitFor();
  check("the day shows what was sold", await summary.getByText("4 ventas", { exact: true }).isVisible());
  check("sales of up to S/ 5 are added for the daily receipt", await summary.getByText("S/ 5.50 · 2").isVisible());
  check("profit leaves misc items out", await summary.getByText("Sin contar S/ 7.00 de productos varios").isVisible());
  await desktop.page.getByRole("button", { name: /CI-00000003/ }).click();
  await dialog(desktop.page).getByText("CONTROL INTERNO").waitFor();
  check("a past ticket can be printed again", await dialog(desktop.page).getByRole("button", { name: "Imprimir" }).isVisible());
  await dialog(desktop.page).getByRole("button", { name: "Cerrar" }).click();
  const pendingStock = desktop.page.getByRole("region", { name: "Por regularizar" });
  check("what was sold without stock waits for review", await pendingStock.getByText("Leche Gloria").isVisible());
  await desktop.page.screenshot({ path: shots + "89-sales-day-desktop.png", fullPage: true });
  await pendingStock.getByRole("button", { name: "Revisado" }).click();
  await pendingStock.waitFor({ state: "detached" });
  check("a reviewed shortage leaves the list", true);
  await desktop.page.screenshot({ path: shots + "87-registered-desktop.png" });
  await desktop.context.close();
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
