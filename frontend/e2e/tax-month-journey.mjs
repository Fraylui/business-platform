// Loop 17 in the browser: a business without a RUC is sent to Ajustes; with one, the owner sees the month's sales,
// IGV and income tax, the due date by the RUC, and the screen fits on a phone.
import { api, BASE, check, journey, overflow, shots, suffix, watch } from "./support.mjs";

const PASSWORD = "mi mes con la sunat";
const PLATFORM = process.env.PLATFORM_URL ?? "http://localhost:8080";

await journey(async (browser) => {
  const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  watch(page);
  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: "Bodega Don Lucho",
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Luis",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `95${suffix}`,
    password: PASSWORD,
  });
  const business = `/businesses/${registered.businessId}`;

  await page.goto(`${BASE}/mi-mes-sunat`);
  await page.getByText("Tu negocio todavía no tiene régimen").waitFor();
  check("without a RUC the owner is sent to Ajustes", await page.getByRole("link", { name: "Ir a Ajustes" }).isVisible());

  await api(page, "PUT", `${business}/einvoice/profile`, { regime: "RMT", ruc: "20100070970", legalName: "BODEGA DON LUCHO E.I.R.L.", defaultDocument: "RECEIPT" });
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const created = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT", name: "Gaseosa Inca Kola 500 ml", unit: "UNIT", tracking: "NONE", requiresPrescription: false,
    presentations: [{ name: "Unidad", factor: 1000, priceCents: 1180 }],
  });
  await api(page, "POST", `${business}/stock-movements`, { productId: created.id, branchId: branch, action: "OPENING", quantity: 20000, totalCostCents: 10000 });
  const presentationId = (await api(page, "GET", `${business}/products/${created.id}`)).presentations[0].id;
  await api(page, "POST", `${business}/sales`, {
    branchId: branch, payment: { method: "CASH" },
    lines: [{ productId: created.id, presentationId, quantity: 10000, seenPriceCents: 1180 }],
  });

  await page.goto(`${BASE}/mi-mes-sunat`);
  await page.getByText(/La declaración de .* vence (el|hoy)/).waitFor();
  check("it opens the next month to declare, not one already due", true);
  check("the menu offers it under Análisis", await page.getByRole("link", { name: "Tu mes con SUNAT" }).first().isVisible());
  // Before the due day that is last month; this month's sale is one step ahead.
  if (await page.getByRole("button", { name: "Mes siguiente" }).isEnabled()) await page.getByRole("button", { name: "Mes siguiente" }).click();
  const sales = page.getByRole("region", { name: "Ventas del mes" });
  await sales.getByText("S/ 118.00").waitFor();
  check("this month's sales add up", true);
  check("the IGV is taken out of the price", await sales.getByText("S/ 18.00").isVisible());
  const owed = page.getByRole("region", { name: "Lo que te tocaría pagar" });
  check("the MYPE income advance is 1 %", await owed.getByText("Pago a cuenta de renta (1 %)").isVisible());
  check("it says it is an estimate", await owed.getByText(/No reemplaza tu declaración/).isVisible());
  check("the next month cannot be opened yet", await page.getByRole("button", { name: "Mes siguiente" }).isDisabled());
  await page.screenshot({ path: shots + "170-tax-month.png", fullPage: true });

  // Comparing with SUNAT is a paid extra: first a word on what it does, then the comparison itself.
  check("without the extra, comparing is explained", await page.getByText(/Pídelo a la plataforma para activarlo/).isVisible());
  const granted = await fetch(`${PLATFORM}/local/businesses/${registered.businessId}/extras/SUNAT_CHECK`, { method: "POST" });
  check("the platform turns the comparison on", granted.status === 204, String(granted.status));
  await page.reload();
  const row = ["20100070970", "BODEGA DON LUCHO", "202610", "CAR1", "15/10/2026", "", "01", "F009", "", "77", "", "6", "20600000001",
    "PROVEEDOR DESCONOCIDO SAC", "500.00", "90.00", "", "", "", "", "", "", "", "", "590.00", "PEN"].join("|");
  await page.getByLabel("Archivo del SIRE").setInputFiles({ name: "LE20100070970202610000804000011.txt", mimeType: "text/plain", buffer: Buffer.from(`${row}\n`) });
  const unregistered = page.getByRole("region", { name: "Facturas a tu RUC que no registraste" });
  await unregistered.getByText(/PROVEEDOR DESCONOCIDO SAC/).waitFor();
  check("an invoice to the RUC that was never recorded is found", await unregistered.getByText("S/ 590.00").isVisible());
  await page.screenshot({ path: shots + "172-sunat-check.png", fullPage: true });

  const phone = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
  const small = await phone.newPage();
  await small.goto(`${BASE}/ingresar`);
  await small.getByLabel("Celular").fill(`95${suffix}`);
  await small.getByLabel("Contraseña", { exact: true }).fill(PASSWORD);
  await small.getByRole("button", { name: "Ingresar", exact: true }).click();
  await small.waitForURL((url) => !url.pathname.startsWith("/ingresar"));
  await small.goto(`${BASE}/mi-mes-sunat`);
  await small.getByText(/La declaración de .* vence (el|hoy)/).waitFor();
  check("it fits on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "171-tax-month-phone.png", fullPage: true });
  await phone.close();
});
