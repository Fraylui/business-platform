// Takes screenshots of the main screens in light and dark, on a laptop and a phone, to review the design.
// Usage: node e2e/look.mjs [prefix] [routes...]; "node e2e/look.mjs demo -" only creates the business (LOOK_PHONE, LOOK_PASSWORD).
import { chromium } from "playwright-core";
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

const BASE = process.env.JOURNEY_URL ?? "http://localhost:4173";
const shots = fileURLToPath(new URL("./screenshots/look/", import.meta.url));
mkdirSync(shots, { recursive: true });
const [prefix = "look", ...wanted] = process.argv.slice(2);
const routes = wanted.length > 0 ? wanted : ["/", "/inicio", "/ventas", "/productos", "/caja", "/reportes", "/clientes"];
const suffix = String(Date.now()).slice(-7);
const phone = process.env.LOOK_PHONE ?? `97${suffix}`;
const password = process.env.LOOK_PASSWORD ?? "una revision de diseño";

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

const browser = await chromium.launch({ channel: "chrome", headless: true });
try {
  const seed = await browser.newPage();
  await seed.goto(`${BASE}/ingresar`);
  const registered = await api(seed, "POST", "/onboarding/businesses", {
    tradeName: "Bodega Rosa",
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone,
    password,
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(seed, "GET", `${business}/branches`))[0].id;
  const catalog = [
    ["Arroz Costeño 5 kg", 2450, 40, 16000],
    ["Leche Gloria azul", 450, 60, 18000],
    ["Aceite Primor 1 L", 1090, 25, 20000],
    ["Azúcar rubia 1 kg", 420, 50, 15000],
    ["Fideos Don Vittorio", 380, 80, 20000],
    ["Gaseosa Inca Kola 1.5 L", 650, 36, 16000],
    ["Pan francés", 30, 200, 4000],
    ["Huevos x 15", 1350, 12, 13000],
  ];
  const products = [];
  for (const [name, price, units, cost] of catalog) {
    const created = await api(seed, "POST", `${business}/products`, {
      kind: "PRODUCT", name, unit: "UNIT", tracking: "NONE", requiresPrescription: false, minimumStock: 10000,
      presentations: [{ name: "Unidad", factor: 1000, priceCents: price }],
    });
    await api(seed, "POST", `${business}/stock-movements`, { productId: created.id, branchId: branch, action: "OPENING", quantity: units * 1000, totalCostCents: cost });
    products.push({ id: created.id, price, presentationId: (await api(seed, "GET", `${business}/products/${created.id}`)).presentations[0].id });
  }
  const methods = ["CASH", "YAPE", "CASH", "PLIN", "CASH", "CARD"];
  for (let index = 0; index < 18; index += 1) {
    const first = products[index % products.length];
    const second = products[(index * 3 + 1) % products.length];
    await api(seed, "POST", `${business}/sales`, {
      branchId: branch, payment: { method: methods[index % methods.length], walletConfirmed: true },
      lines: [
        { productId: first.id, presentationId: first.presentationId, quantity: 1000 + (index % 3) * 1000, seenPriceCents: first.price },
        { productId: second.id, presentationId: second.presentationId, quantity: 1000, seenPriceCents: second.price },
      ],
    });
  }
  await seed.close();

  if (routes[0] === "-") {
    console.log(`demo ready: ${phone}`);
    process.exit(0);
  }
  const looks = [
    { name: "laptop-light", viewport: { width: 1440, height: 900 }, colorScheme: "light" },
    { name: "laptop-dark", viewport: { width: 1440, height: 900 }, colorScheme: "dark" },
    { name: "phone-light", viewport: { width: 390, height: 844 }, colorScheme: "light", isMobile: true, hasTouch: true },
    { name: "phone-dark", viewport: { width: 390, height: 844 }, colorScheme: "dark", isMobile: true, hasTouch: true },
  ];
  // LOOK_ONLY=laptop-light,phone-dark keeps only those variants.
  const only = process.env.LOOK_ONLY?.split(",").map((name) => name.trim());
  for (const look of looks.filter((item) => !only || only.includes(item.name))) {
    const context = await browser.newContext({ viewport: look.viewport, colorScheme: look.colorScheme, isMobile: look.isMobile, hasTouch: look.hasTouch });
    const page = await context.newPage();
    await page.goto(`${BASE}/ingresar`);
    await page.getByLabel("Celular").fill(phone);
    await page.getByLabel("Contraseña", { exact: true }).fill(password);
    await page.getByRole("button", { name: "Ingresar", exact: true }).click();
    await page.waitForURL((url) => !url.pathname.startsWith("/ingresar"));
    for (const route of routes) {
      await page.goto(`${BASE}${route}`);
      await page.waitForLoadState("networkidle");
      await page.waitForTimeout(600);
      const file = `${prefix}-${look.name}${route === "/" ? "-vender" : route.replaceAll("/", "-")}.png`;
      await page.screenshot({ path: shots + file, fullPage: look.name.startsWith("phone") });
    }
    await context.close();
  }
  console.log(`ok ${shots}`);
} finally {
  await browser.close();
}
