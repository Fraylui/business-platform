import { chromium } from "playwright-core";
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

// The signed-in frame: the side menu on a computer, the top bar on a phone.
const signedIn = (target) => target.getByRole("button", { name: /^Avisos/ }).first();
// On a phone everything else waits under "Más"; on a computer it is already in the side menu.
async function openMenu(target) {
  const more = target.getByRole("button", { name: "Más" });
  if (await more.isVisible()) await more.click();
}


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
const card = (page) => page.getByRole("dialog", { name: "Cliente", exact: true });

/** Same calls the screens make, so the journey starts from a business that already lent. */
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
  const context = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
  const page = await context.newPage();
  page.on("console", (message) => {
    if (message.type() === "error" && !/status of 40[139]/.test(message.text()) && !(rejectionExpected && /status of 422/.test(message.text()))) problems.push(message.text());
  });
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));

  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: `Bodega Fiado ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `95${suffix}`,
    password: "cada sol fiado se cobra",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const rice = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT", name: "Arroz", unit: "UNIT", tracking: "NONE", requiresPrescription: false,
    presentations: [{ name: "Kilo", factor: 1000, priceCents: 1000 }],
  });
  const presentationId = (await api(page, "GET", `${business}/products/${rice.id}`)).presentations[0].id;
  await api(page, "POST", `${business}/stock-movements`, { productId: rice.id, branchId: branch, action: "OPENING", quantity: 50000 });

  await page.goto(`${BASE}/clientes`);
  await page.getByText("Aún no hay clientes").waitFor();
  check("the bar fits on a small phone", (await overflow(page)) <= 0);
  check("the business name stays readable", (await page.locator(".app-topbar p, .app-sidebar p").first().innerText()).length > 4);

  await page.getByRole("button", { name: "Nuevo" }).click();
  await dialog(page).getByLabel("Nombres").fill("Juana");
  await dialog(page).getByLabel("Apellido paterno (opcional)").fill("Mendoza");
  await dialog(page).getByLabel("Apellido materno (opcional)").fill("Ccori");
  await dialog(page).getByLabel("Celular (opcional)").fill("987 654 321");
  await dialog(page).getByLabel("Límite de fiado (S/, opcional)").fill("50");
  await page.screenshot({ path: shots + "100-customer-form.png", fullPage: true });
  await dialog(page).getByRole("button", { name: "Guardar cliente" }).click();
  await card(page).getByRole("heading", { name: "Juana Mendoza Ccori" }).waitFor();
  check("names and surnames are entered apart and shown together", true);
  check("a new customer owes nothing", await card(page).getByText("No debe nada").isVisible());
  await card(page).getByRole("button", { name: "Cerrar" }).click();

  const juana = (await api(page, "GET", `${business}/customers?search=juana`))[0].id;
  await api(page, "POST", `${business}/sales`, {
    branchId: branch,
    payment: { method: "CASH" },
    credit: { customerId: juana, amountCents: 2500 },
    lines: [{ productId: rice.id, presentationId, quantity: 3000, seenPriceCents: 1000 }],
  });
  await page.reload();
  await page.getByRole("button", { name: /Juana Mendoza Ccori/ }).waitFor();
  check("the list shows how much each customer owes", await page.getByText("Te deben S/ 25.00").isVisible());

  await page.getByRole("button", { name: /Juana Mendoza Ccori/ }).click();
  await card(page).getByText("Debe desde hoy").waitFor();
  check("the card shows the debt and since when", await card(page).getByText("S/ 25.00").first().isVisible());
  const reminder = await card(page).getByRole("link", { name: "Recordar por WhatsApp" }).getAttribute("href");
  check("the reminder opens WhatsApp with the balance", reminder?.startsWith("https://wa.me/51987654321?text=") && decodeURIComponent(reminder).includes("S/ 25.00"), reminder ?? "");
  check("the account lists the credit sale", await card(page).getByText("Fiado · CI-00000001").isVisible());

  await card(page).getByRole("button", { name: "Registrar abono" }).click();
  await card(page).getByLabel("¿Cuánto paga?").fill("30");
  await card(page).getByRole("form", { name: "Registrar abono" }).getByRole("button", { name: "Registrar abono" }).click();
  check("a payment above the debt is stopped", await card(page).getByText("No puede pagar más de lo que debe (S/ 25.00).").isVisible());
  await card(page).getByLabel("¿Cuánto paga?").fill("10");
  await card(page).getByRole("form", { name: "Registrar abono" }).getByRole("button", { name: "Registrar abono" }).click();
  await page.getByText("Abono registrado. Debe S/ 15.00").waitFor();
  check("a payment lowers the debt", true);
  await card(page).getByText(/Abono · Efectivo/).waitFor();
  await page.screenshot({ path: shots + "101-customer-card.png", fullPage: true });
  check("the customer card fits on a phone", (await overflow(page)) <= 0);
  await card(page).getByRole("button", { name: "Cerrar" }).click();

  await page.goto(`${BASE}/caja`);
  await page.getByText("Efectivo que debe haber hoy").waitFor();
  check("cash collected from a debt is in the drawer", await page.getByRole("region", { name: "Efectivo de hoy" }).getByText("S/ 15.00").first().isVisible());

  await page.goto(`${BASE}/clientes`);
  await page.getByRole("button", { name: /Juana Mendoza Ccori/ }).click();
  await card(page).getByRole("button", { name: "Registrar abono" }).click();
  await card(page).getByLabel("¿Cuánto paga?").fill("5");
  await card(page).getByRole("button", { name: "Yape", exact: true }).click();
  check("a wallet payment asks whether it was seen", await card(page).getByLabel("Ya vi el pago en el celular del negocio").isVisible());
  await card(page).getByRole("form", { name: "Registrar abono" }).getByRole("button", { name: "Registrar abono" }).click();
  await page.getByText("Abono registrado. Debe S/ 10.00").waitFor();
  await card(page).getByText("Abono · Yape · por confirmar").waitFor();
  check("an unseen wallet payment waits for confirmation", true);
  await card(page).getByRole("button", { name: "Cerrar" }).click();

  await page.goto(`${BASE}/caja`);
  const waiting = page.getByRole("region", { name: "Pagos por confirmar" });
  await waiting.getByText("Yape · Abono de Juana Mendoza Ccori").waitFor();
  check("the debt payment waits with the sales to confirm", true);
  await page.screenshot({ path: shots + "104-credit-wallet-review.png", fullPage: true });
  await waiting.getByRole("button", { name: "No llegó" }).click();
  await waiting.getByLabel("¿Qué pasó con este pago?").fill("No apareció en el Yape del negocio");
  await waiting.getByRole("button", { name: "Guardar" }).click();
  await waiting.waitFor({ state: "detached" });
  const back = (await api(page, "GET", `${business}/customers?search=juana`))[0].balanceCents;
  check("a payment that never arrived puts the debt back", back === 1500, String(back));

  await openMenu(page);
  check("the menu keeps the other routes", await page.getByRole("link", { name: "Equipo" }).isVisible());
  await page.keyboard.press("Escape");
  check("the menu closes with Escape", (await page.getByRole("link", { name: "Equipo" }).count()) === 0);
  await context.close();

  const desktop = await browser.newContext({ viewport: { width: 1366, height: 820 } });
  const counter = await desktop.newPage();
  counter.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));
  await counter.goto(`${BASE}/ingresar`);
  await counter.getByLabel("Celular").fill(`95${suffix}`);
  await counter.getByLabel("Contraseña", { exact: true }).fill("cada sol fiado se cobra");
  await counter.getByRole("button", { name: "Ingresar", exact: true }).click();
  // The owner starts on the day's overview and goes to the counter from there.
  await counter.getByRole("link", { name: "Ir a vender" }).click();
  await counter.getByLabel(/^Buscar/).fill("arroz");
  await counter.getByRole("button", { name: /Agregar Arroz/ }).click();
  await counter.getByRole("button", { name: "Fiar", exact: true }).click();
  await dialog(counter).getByLabel(/Buscar cliente/).fill("Pedro Ramos");
  await dialog(counter).getByRole("button", { name: /Anotar cliente nuevo/ }).click();
  const owedPanel = counter.getByRole("region", { name: "Fiado" });
  await owedPanel.getByText("Pedro Ramos", { exact: true }).waitFor();
  check("a new customer is noted at the counter with only a name", true);
  check("without a limit the counter warns before lending", await owedPanel.getByText(/no tiene límite de fiado/).isVisible());
  await owedPanel.getByLabel("Paga ahora (opcional)").fill("4");
  check("what stays owed is shown before charging", await owedPanel.getByText("S/ 6.00", { exact: true }).isVisible());
  await counter.screenshot({ path: shots + "102-counter-credit.png", fullPage: true });
  await counter.getByRole("button", { name: /^Cobrar/ }).click();
  const receipt = counter.getByLabel("Venta en curso").locator(".torn-paper");
  await receipt.getByText("CONTROL INTERNO").waitFor();
  const printed = await receipt.innerText();
  check("the ticket shows what was paid, owed and the balance", printed.includes("Pagado") && printed.includes("S/ 4.00") && printed.includes("Saldo de Pedro Ramos"), printed.replace(/\s+/g, " ").slice(0, 200));
  await counter.screenshot({ path: shots + "103-credit-ticket.png", fullPage: true });
  const pedro = (await api(counter, "GET", `${business}/customers?search=pedro`))[0];
  check("the counter credit reaches the customer's account", pedro.balanceCents === 600, String(pedro.balanceCents));
  await desktop.close();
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
