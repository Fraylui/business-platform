// Walks a boutique through sizes and colors: the product form, the stock grid, the counter and a printed label sheet.
// Usage: node e2e/boutique-look.mjs (with the backend and `pnpm start` running).
import { chromium } from "playwright-core";
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

const BASE = process.env.JOURNEY_URL ?? "http://localhost:4173";
const shots = fileURLToPath(new URL("./screenshots/boutique/", import.meta.url));
mkdirSync(shots, { recursive: true });
const phone = `96${String(Date.now()).slice(-7)}`;
const failures = [];
const check = (name, ok) => {
  console.log(`${ok ? "ok  " : "FAIL"} ${name}`);
  if (!ok) failures.push(name);
};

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
  const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: "Boutique Killa",
    districtCode: "050101",
    categoryCodes: ["clothing"],
    ownerFirstNames: "Killa",
    ownerPaternalSurname: "Ccori",
    ownerMaternalSurname: "Huamán",
    phone,
    password: "una boutique de prueba",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const created = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT",
    name: "Polo básico algodón",
    unit: "UNIT",
    tracking: "NONE",
    requiresPrescription: false,
    variantAxes: ["Talla", "Color"],
    variants: [
      { values: ["S", "Negro"] },
      { values: ["S", "Blanco"] },
      { values: ["M", "Negro"] },
      { values: ["M", "Blanco"], barcode: "7751234567895" },
      { values: ["L", "Negro"] },
    ],
    presentations: [{ name: "Unidad", factor: 1000, priceCents: 3500 }],
  });
  const detail = await api(page, "GET", `${business}/products/${created.id}`);
  const stock = { "S · Negro": 3, "S · Blanco": 2, "M · Negro": 5, "M · Blanco": 0, "L · Negro": 1 };
  for (const variant of detail.variants) {
    if (stock[variant.name] > 0) {
      await api(page, "POST", `${business}/stock-movements`, { productId: created.id, variantId: variant.id, branchId: branch, action: "OPENING", quantity: stock[variant.name] * 1000 });
    }
  }

  // The form: sizes and colors as chips, and every combination built.
  await page.goto(`${BASE}/productos`);
  await page.getByText("Polo básico algodón").first().click();
  await page.getByRole("region", { name: "Stock por talla y color" }).waitFor();
  check("the card shows the stock grid", true);
  check("the grid totals 11", (await page.getByRole("region", { name: "Stock por talla y color" }).textContent()).includes("11"));
  await page.screenshot({ path: `${shots}card.png`, fullPage: true });
  await page.getByRole("button", { name: "Editar" }).click();
  await page.getByRole("button", { name: "Por talla y color" }).waitFor();
  await page.screenshot({ path: `${shots}form.png`, fullPage: true });
  check("editing keeps the never-made combination off", (await page.getByRole("button", { name: "L · Blanco: no se vende" }).count()) === 1);

  // The counter: one tap for the size, one for the color.
  await page.goto(`${BASE}/`);
  await page.getByLabel(/^Buscar/).fill("polo");
  await page.getByRole("button", { name: /Agregar Polo/ }).click();
  await page.getByRole("group", { name: "¿Qué talla?" }).getByRole("button", { name: /^M/ }).click();
  await page.getByRole("group", { name: "¿Qué color?" }).waitFor();
  // Selling without stock is allowed with a warning unless the owner blocks it: the sold-out color says so.
  check("a sold-out combination says so", ((await page.getByRole("group", { name: "¿Qué color?" }).getByRole("button", { name: /Blanco/ }).textContent()) ?? "").includes("Sin stock"));
  check("a combination never made is not offered", (await page.getByRole("group", { name: "¿Qué talla?" }).getByRole("button", { name: /^XL/ }).count()) === 0);
  await page.screenshot({ path: `${shots}counter.png` });

  // Labels: create the missing codes and print a sheet.
  await page.goto(`${BASE}/etiquetas?producto=${created.id}`);
  await page.getByRole("button", { name: "Crear los códigos que faltan" }).click();
  await page.getByRole("button", { name: /^Imprimir/ }).waitFor();
  await page.waitForFunction(() => !document.body.textContent.includes("Sin código"));
  check("every variant got a code", true);
  check("the labels carry internal EAN-13 codes", (await page.locator("#label-preview").textContent()).includes("200000"));
  await page.screenshot({ path: `${shots}labels.png`, fullPage: true });
  await page.emulateMedia({ media: "print" });
  await page.pdf({ path: `${shots}labels.pdf`, preferCSSPageSize: true, printBackground: true });
  check("the label sheet prints", true);
  await page.emulateMedia({ media: "screen" });
  await page.getByText("Rollo", { exact: true }).click();
  await page.emulateMedia({ media: "print" });
  await page.pdf({ path: `${shots}labels-roll.pdf`, preferCSSPageSize: true, printBackground: true });
} catch (error) {
  failures.push(String(error));
  console.error(error);
} finally {
  await browser.close();
}
if (failures.length > 0) {
  console.error(`${failures.length} checks failed`);
  process.exit(1);
}
console.log("Boutique journey passed.");
