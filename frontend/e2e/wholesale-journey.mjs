// Loop 21 in the browser: a hardware store gets the wholesale extra, sets prices by quantity and a kind of customer,
// sells by quantity and to a maestro de obra, saves the sale as a quote, shares it, sells it, and sees it in Reportes.
import { api, BASE, check, journey, overflow, shots, suffix, watch } from "./support.mjs";

const PLATFORM = process.env.PLATFORM_URL ?? "http://localhost:8080";
const PASSWORD = "los clavos de la ferreteria";

await journey(async (browser) => {
  const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  watch(page);
  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: "Ferretería El Maestro",
    districtCode: "050101",
    categoryCodes: ["hardware-store"],
    ownerFirstNames: "Rosa",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `96${suffix}`,
    password: PASSWORD,
  });
  const business = `/businesses/${registered.businessId}`;
  const branches = await api(page, "GET", `${business}/branches`);
  const branchId = branches[0].id;
  const product = async (name, priceCents) => {
    const created = await api(page, "POST", `${business}/products`, {
      kind: "PRODUCT", name, unit: "UNIT", tracking: "NONE", requiresPrescription: false,
      presentations: [{ name: "Unidad", factor: 1000, priceCents }],
    });
    await api(page, "POST", `${business}/stock-movements`, { productId: created.id, branchId, action: "OPENING", quantity: 500000 });
    return created.id;
  };
  await product("Clavos de 2 pulgadas", 500);
  await product("Cemento Sol", 3000);

  // 1. The platform turns the extra on.
  const granted = await fetch(`${PLATFORM}/local/businesses/${registered.businessId}/extras/WHOLESALE`, { method: "POST" });
  check("the platform turns wholesale prices on", granted.status === 204, String(granted.status));

  // 2. Prices by quantity on the product card.
  await page.goto(`${BASE}/productos`);
  await page.getByRole("button", { name: /Clavos de 2 pulgadas/ }).first().click();
  const tiers = page.getByRole("region", { name: "Precio por cantidad" });
  await tiers.getByRole("button", { name: "Agregar" }).click();
  await tiers.getByRole("button", { name: "Otro precio por cantidad" }).click();
  await tiers.getByLabel("Cantidad mínima del precio 1").fill("12");
  await tiers.getByLabel("Precio 1", { exact: true }).fill("4.50");
  await tiers.getByRole("button", { name: "Otro precio por cantidad" }).click();
  await tiers.getByLabel("Cantidad mínima del precio 2").fill("50");
  await tiers.getByLabel("Precio 2", { exact: true }).fill("4.80");
  check("a dearer second price by quantity is explained", await tiers.getByText(/menor que el normal y que el anterior/).isVisible());
  await tiers.getByLabel("Precio 2", { exact: true }).fill("4.20");
  await tiers.getByRole("button", { name: "Guardar" }).click();
  await tiers.getByText("Desde 50 u.").waitFor();
  check("the product sells cheaper from 12 and from 50", await tiers.getByText("Desde 12 u.").isVisible());
  await page.screenshot({ path: shots + "210-price-tiers.png", fullPage: true });

  // 3. A kind of customer in Ajustes.
  await page.goto(`${BASE}/ajustes`);
  const types = page.getByRole("region", { name: "Tipos de cliente" });
  await types.getByRole("button", { name: "Nuevo tipo de cliente" }).click();
  await types.getByLabel("Nombre").fill("Maestro de obra");
  await types.getByRole("button", { name: "Crear tipo" }).click();
  await types.getByText("10 % menos").waitFor();
  check("the kind of customer is saved with its percentage", await types.getByText("Maestro de obra", { exact: true }).isVisible());
  check("quotes keep their prices 7 days by default", (await page.getByRole("region", { name: "Proformas" }).getByRole("textbox").inputValue()) === "7");
  await page.screenshot({ path: shots + "211-customer-types.png", fullPage: true });

  // 4. A customer of that kind.
  const [maestro] = await api(page, "GET", `${business}/customer-types`);
  await api(page, "POST", `${business}/customers`, {
    kind: "PERSON", name: { firstNames: "Juan", paternalSurname: "Mamani" }, phone: "987654321", customerTypeId: maestro.id,
  });
  await page.goto(`${BASE}/clientes`);
  await page.getByRole("button", { name: "Maestro de obra" }).click();
  await page.getByText("Juan Mamani").first().waitFor();
  check("customers can be filtered by their kind", true);

  // 5 to 7. The counter on a phone.
  const phone = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });
  const small = await phone.newPage();
  watch(small);
  await small.goto(`${BASE}/ingresar`);
  await small.getByLabel("Celular").fill(`96${suffix}`);
  await small.getByLabel("Contraseña", { exact: true }).fill(PASSWORD);
  await small.getByRole("button", { name: "Ingresar", exact: true }).click();
  await small.waitForURL((url) => !url.pathname.startsWith("/ingresar"));
  await small.goto(`${BASE}/`);
  await small.getByRole("heading", { name: "Tus productos" }).waitFor();
  const add = small.getByRole("button", { name: /Agregar Clavos de 2 pulgadas/ });
  for (let unit = 0; unit < 9; unit += 1) await add.click();
  await small.getByRole("button", { name: /^Ver venta/ }).click();
  const sale = small.getByRole("dialog", { name: "Venta en curso" });
  check("near a price by quantity the counter hints at it", await sale.getByText("Desde 12 u.: S/ 4.50").isVisible());
  for (let unit = 0; unit < 3; unit += 1) await sale.getByRole("button", { name: "Sumar uno de Clavos de 2 pulgadas" }).click();
  await sale.getByText(/^Desde 12 u.(?!:)/).waitFor();
  check("twelve units take the price by quantity", await sale.getByText("S/ 54.00").first().isVisible());
  check("the normal price is struck through", (await sale.locator("s", { hasText: "S/ 5.00" }).count()) > 0);
  check("the counter fits on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "212-counter-tier.png", fullPage: true });
  await sale.getByRole("button", { name: "Cerrar" }).click();

  await small.getByRole("button", { name: /Agregar Cemento Sol/ }).click();
  await small.getByRole("button", { name: /^Ver venta/ }).click();
  await sale.getByRole("button", { name: /Público general/ }).click();
  const who = small.getByRole("dialog", { name: "¿Para quién es la venta?" });
  await who.getByLabel(/Buscar cliente/).fill("Juan");
  await who.getByRole("button", { name: /Juan Mamani/ }).click();
  await sale.getByText("Precio Maestro de obra").waitFor();
  check("the maestro pays his price where it is the lowest", await sale.getByText("S/ 27.00").first().isVisible());
  check("the price by quantity still wins where it is lower", await sale.getByText(/^Desde 12 u.(?!:)/).isVisible());
  await small.screenshot({ path: shots + "213-counter-maestro.png", fullPage: true });

  await sale.getByRole("button", { name: "Guardar como proforma" }).click();
  await small.waitForURL((url) => url.pathname === "/ventas/proformas");
  const quote = small.getByRole("dialog", { name: "Proforma P-000001" });
  await quote.getByText("Proforma. No es comprobante de pago").first().waitFor();
  check("the sale is saved as quote P-000001", true);
  check("the quote adds up the sale", await quote.getByText("S/ 81.00").first().isVisible());

  // 8. Share it.
  const whatsapp = await quote.getByRole("link", { name: "WhatsApp" }).getAttribute("href");
  const text = decodeURIComponent(whatsapp?.split("text=")[1] ?? "");
  check("the WhatsApp text has the number, the total, the validity and the notice",
    text.includes("P-000001") && text.includes("S/ 81.00") && text.includes("Válida hasta") && text.includes("No es comprobante de pago"), text.slice(0, 80));
  check("quotes fit on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "214-quote.png", fullPage: true });

  // 9. Sell it.
  await quote.getByRole("button", { name: "Vender esta proforma" }).click();
  await small.waitForURL((url) => url.pathname === "/");
  await small.getByRole("button", { name: /^Ver venta/ }).click();
  await sale.getByText("Vendiendo la proforma P-000001.").waitFor();
  check("the counter loads the quote with its customer", await sale.getByText("Juan Mamani").isVisible());
  await sale.getByRole("button", { name: "Cerrar" }).click();
  await small.getByRole("button", { name: "Cobrar", exact: true }).click();
  await small.getByRole("dialog").getByRole("button", { name: /^Cobrar/ }).last().click();
  let converted = [];
  for (let attempt = 0; attempt < 20 && converted.length === 0; attempt += 1) {
    await small.waitForTimeout(500);
    converted = await api(page, "GET", `${business}/quotes?status=CONVERTED`);
  }
  check("selling the quote marks it converted", converted.length === 1 && converted[0].code === "P-000001");
  await phone.close();

  // 10. Reportes.
  await page.goto(`${BASE}/reportes`);
  const wholesaleLine = page.locator("p", { hasText: "A precio por mayor vendiste" });
  await wholesaleLine.waitFor();
  const said = (await wholesaleLine.textContent()) ?? "";
  check("reports say how much sold at wholesale price and what it gave up", said.includes("S/ 81.00") && said.includes("S/ 9.00"), said);
  await page.screenshot({ path: shots + "215-reports-wholesale.png", fullPage: true });
});
