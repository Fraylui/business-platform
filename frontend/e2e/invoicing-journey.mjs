// Loop 16 in the browser: a business with internal control only never sees SUNAT; once it pays for invoicing it
// sets it up in five steps, sells with an invoice, prints it with its QR and follows it in Ventas.
import { fileURLToPath } from "node:url";
import { api, BASE, check, journey, suffix, watch } from "./support.mjs";

const PLATFORM = process.env.PLATFORM_URL ?? "http://localhost:8080";
const certificate = fileURLToPath(new URL("../../backend/src/test/resources/einvoice/test-certificate.p12", import.meta.url));
const PASSWORD = "una facturación de prueba";

await journey(async (browser) => {
  const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  watch(page);
  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: "Bodega Rosita",
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `94${suffix}`,
    password: PASSWORD,
  });
  const business = `/businesses/${registered.businessId}`;
  const product = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT",
    name: "Arroz Costeño 1 kg",
    unit: "UNIT",
    tracking: "NONE",
    requiresPrescription: false,
    presentations: [{ name: "Unidad", factor: 1000, priceCents: 2000 }],
  });

  // Internal control only: nothing about SUNAT anywhere.
  await page.goto(`${BASE}/ajustes`);
  await page.getByRole("region", { name: "Régimen tributario" }).waitFor();
  check("every business sets its tax regime", await page.getByRole("radio", { name: /Sin RUC/ }).waitFor().then(() => true, () => false));
  check("without the extra there is no invoicing guide", (await page.getByRole("region", { name: "Facturación electrónica" }).count()) === 0);
  await page.goto(`${BASE}/`);
  await page.getByLabel(/^Buscar/).fill("arroz");
  await page.getByRole("button", { name: /Agregar Arroz Costeño/ }).click();
  await page.waitForTimeout(800);
  check("without the extra the counter offers no receipt choice", (await page.getByRole("radiogroup", { name: "Comprobante" }).count()) === 0);

  // The business pays for the extra (what the internal panel will do).
  const granted = await fetch(`${PLATFORM}/local/businesses/${registered.businessId}/extras/ELECTRONIC_INVOICING`, { method: "POST" });
  check("the platform turns the paid extra on", granted.status === 204, String(granted.status));

  await page.goto(`${BASE}/ajustes`);
  const regime = page.getByRole("region", { name: "Régimen tributario" });
  await regime.getByRole("radio", { name: /MYPE Tributario/ }).click();
  await regime.getByLabel("RUC").fill("20000000001");
  await regime.getByLabel("Razón social").fill("BODEGA ROSITA E.I.R.L.");
  await regime.getByLabel("Dirección fiscal").fill("Jr. Callao 123, Huamanga");
  await regime.getByLabel("Ubigeo").fill("050101");
  await regime.getByRole("button", { name: "Boleta", exact: true }).click();
  await regime.getByRole("button", { name: "Guardar" }).click();
  await regime.getByText("Guardado para todos").waitFor();
  check("the business data is saved", true);

  const guide = page.getByRole("region", { name: "Facturación electrónica" });
  await guide.getByText("Tu firma digital").waitFor();
  await guide.locator('input[type="file"]').setInputFiles(certificate);
  await guide.getByLabel("Contraseña del certificado").fill("prueba123");
  await guide.getByLabel("Tu contraseña").fill(PASSWORD);
  await guide.getByRole("button", { name: "Guardar firma" }).click();
  await guide.getByLabel("Usuario secundario", { exact: true }).waitFor();
  check("the certificate is kept after confirming who you are", true);

  await guide.getByLabel("Usuario secundario", { exact: true }).fill("factura1");
  await guide.getByLabel("Clave del usuario secundario").fill("clave-sol");
  await guide.getByLabel("Tu contraseña").fill(PASSWORD);
  await guide.getByRole("button", { name: "Guardar acceso" }).click();
  await guide.getByRole("button", { name: "Probar con SUNAT" }).waitFor();
  await page.screenshot({ path: "e2e/screenshots/invoicing-guide.png", fullPage: true });

  // The real test environment of SUNAT, with a RUC that belongs to nobody.
  await guide.getByRole("button", { name: "Probar con SUNAT" }).click();
  const passed = await guide.getByText("SUNAT aceptó tu prueba").waitFor({ timeout: 70000 }).then(() => true).catch(() => false);
  check("SUNAT's test environment accepts the sample invoice", passed);
  if (!passed) return;

  await guide.getByLabel("Entiendo, quiero emitir de verdad").check();
  await guide.getByRole("button", { name: "Activar emisión real" }).click();
  await guide.getByText("Emitiendo boletas y facturas").waitFor();
  check("the business goes live", true);

  // Each business decides which customer data it asks, and when; invoicing adds "when invoicing" and the law's lock.
  const asks = page.getByRole("region", { name: "Datos del cliente" });
  await asks.getByRole("radiogroup", { name: "Cuándo pedir dirección" }).getByRole("radio", { name: "Al facturar" }).waitFor();
  check("the business sets which customer data it asks for", await asks.getByText("Por ley, la factura siempre pide").isVisible());

  // The counter: an invoice for a customer with RUC.
  await page.goto(`${BASE}/`);
  await page.getByLabel(/^Buscar/).fill("arroz");
  await page.getByRole("button", { name: /Agregar Arroz Costeño/ }).click();
  const choice = page.getByRole("radiogroup", { name: "Comprobante" }).first();
  await choice.waitFor();
  check("the business default comes chosen", (await choice.getByRole("radio", { name: "Boleta" }).getAttribute("aria-checked")) === "true");
  await choice.getByRole("radio", { name: "Factura" }).click();
  check("charging waits for the RUC", await page.getByRole("button", { name: /^Cobrar/ }).first().isDisabled());
  // The buyer is a customer of the list: a new company is saved from the counter and named on the invoice.
  await page.getByRole("button", { name: "Elegir empresa con RUC" }).first().click();
  const sheet = page.getByRole("dialog");
  await sheet.getByRole("button", { name: "Nueva empresa" }).click();
  await sheet.getByLabel("Razón social").fill("Ferretería Los Andes S.A.C.");
  await sheet.getByLabel("Número de RUC").fill("10467793549");
  await sheet.getByRole("button", { name: "Guardar cliente" }).click();
  await page.getByRole("button", { name: "Ferretería Los Andes S.A.C." }).first().waitFor();
  check("a new company is saved from the counter and chosen for the invoice", true);
  await page.getByRole("button", { name: /^Cobrar/ }).first().click();
  await page.getByText("F001-00000001").first().waitFor();
  check("the ticket says it is an electronic invoice", await page.getByText("Factura electrónica").first().isVisible());
  check("the ticket carries its QR", (await page.getByRole("img", { name: /Código QR de F001-1/ }).count()) > 0);
  await page.screenshot({ path: "e2e/screenshots/invoicing-ticket.png", fullPage: true });

  await page.goto(`${BASE}/ventas`);
  const receipts = page.getByRole("region", { name: "Comprobantes electrónicos" });
  await receipts.waitFor();
  check("Ventas lists the day's receipts with their state", await receipts.getByText("F001-1").isVisible());

  await page.goto(`${BASE}/productos`);
  await page.getByText("Arroz Costeño 1 kg").first().click();
  check("the product card shows how it goes on a receipt", await page.getByRole("region", { name: "En la boleta o factura" }).waitFor({ timeout: 10000 }).then(() => true, () => false));

  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto(`${BASE}/ajustes`);
  await page.getByRole("region", { name: "Facturación electrónica" }).waitFor();
  await page.screenshot({ path: "e2e/screenshots/invoicing-phone.png", fullPage: true });
  const wide = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  check("settings fit a phone", wide <= 0, String(wide));
  void product;
});
