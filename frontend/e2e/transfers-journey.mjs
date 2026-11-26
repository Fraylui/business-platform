// Loop 22 in the browser: a shop gets a second branch, sends goods with a lot and a serial, prints the internal
// document, receives less than sent with a reason, sees the stock of each branch and the loss, and sends and receives
// in one step; the screen fits on a phone.
import { api, BASE, check, journey, overflow, shots, suffix, watch } from "./support.mjs";

const PLATFORM = process.env.PLATFORM_URL ?? "http://localhost:8080";
const PASSWORD = "dos locales en huamanga";

await journey(async (browser) => {
  const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  watch(page);
  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: "Botica Dos Locales",
    districtCode: "050101",
    categoryCodes: ["hardware-store"],
    ownerFirstNames: "Rosa",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `95${suffix}`,
    password: PASSWORD,
  });
  const business = `/businesses/${registered.businessId}`;

  // 1. Two branches: the platform allows two, the owner renames the first and adds the second.
  const allowed = await fetch(`${PLATFORM}/local/businesses/${registered.businessId}/branches/2`, { method: "POST" });
  check("the platform allows a second branch", allowed.status === 204, String(allowed.status));
  await page.goto(`${BASE}/ajustes`);
  const branchesBlock = page.getByRole("region", { name: "Sucursales" });
  await branchesBlock.getByRole("button", { name: "Renombrar" }).click();
  await branchesBlock.getByLabel("Nuevo nombre").fill("Centro");
  await branchesBlock.getByRole("button", { name: "Guardar" }).click();
  await branchesBlock.getByText("Centro").waitFor();
  await branchesBlock.getByRole("button", { name: "Nueva sucursal" }).click();
  await branchesBlock.getByLabel("Nombre de la sucursal").fill("Mercado");
  await branchesBlock.getByRole("button", { name: "Agregar" }).click();
  await branchesBlock.getByText("Mercado").waitFor();
  check("the owner has two branches", (await api(page, "GET", `${business}/branches`)).length === 2);
  await page.screenshot({ path: shots + "220-branches.png", fullPage: true });

  const branches = await api(page, "GET", `${business}/branches`);
  const centro = branches.find((branch) => branch.name === "Centro").id;
  const mercado = branches.find((branch) => branch.name === "Mercado").id;
  const product = async (name, tracking, stock) => {
    const created = await api(page, "POST", `${business}/products`, {
      kind: "PRODUCT", name, unit: "UNIT", tracking, ...(tracking === "SERIAL" ? { serialKind: "GENERIC" } : {}), requiresPrescription: false,
      presentations: [{ name: "Unidad", factor: 1000, priceCents: 500 }],
    });
    await api(page, "POST", `${business}/stock-movements`, { productId: created.id, branchId: centro, action: "OPENING", ...stock });
    return created.id;
  };
  const tablets = await product("Paracetamol 500 mg", "LOT", { quantity: 20000, lotCode: "L-77", expiresOn: "2099-06-30", totalCostCents: 2000 });
  await product("Celular A15", "SERIAL", { quantity: 1000, serials: ["S-001"], totalCostCents: 50000 });

  // 2. Send 10 tablets and the phone by its serial.
  await page.goto(`${BASE}/traspasos`);
  await page.getByRole("button", { name: "Nuevo traspaso" }).click();
  const form = page.getByRole("dialog", { name: "Nuevo traspaso" });
  await form.getByLabel("Buscar producto para el traspaso").fill("parace");
  await form.getByRole("button", { name: "Paracetamol 500 mg" }).click();
  await form.getByLabel("Cantidad de Paracetamol 500 mg").fill("10");
  await form.getByLabel("Buscar producto para el traspaso").fill("celular");
  await form.getByRole("button", { name: "Celular A15" }).click();
  await form.getByRole("button", { name: "S-001" }).click();
  await form.getByLabel("Nota (opcional)").fill("Lo lleva Juan en la moto");
  await form.getByRole("button", { name: "Enviar", exact: true }).click();
  const card = page.getByRole("dialog", { name: "Traspaso T-000001" });
  await card.getByText("En camino").first().waitFor();
  check("the transfer is on its way", true);
  const atCentro = await api(page, "GET", `${business}/products/${tablets}?branchId=${centro}`);
  check("the stock of the origin goes down", atCentro.stock === 10000, String(atCentro.stock));
  const everywhere = await api(page, "GET", `${business}/products/${tablets}`);
  check("what travels is shown apart from the stock", everywhere.inTransit === 10000 && everywhere.stock === 10000, `${everywhere.stock}/${everywhere.inTransit}`);

  // 3. The document.
  check("the document has its number and the exact notice",
    (await card.getByText("TRASLADO T-000001").first().isVisible())
      && (await card.getByText("Documento interno de traslado. No reemplaza a la guía de remisión.").first().isVisible()));
  check("the document can be printed on a ticket or A4", await card.getByRole("button", { name: "A4" }).isVisible());
  await page.screenshot({ path: shots + "221-transfer-sent.png", fullPage: true });

  // 4. Receive 9 tablets with a reason.
  await card.getByLabel("Cuánto llegó de Paracetamol 500 mg").fill("9");
  check("less than sent asks why", await card.getByText(/por qué llegó menos de Paracetamol/).isVisible());
  await card.getByPlaceholder("Se rompió, faltó en la caja…").fill("Se rompió un blíster");
  await card.getByRole("button", { name: "Confirmar lo que llegó" }).click();
  await card.getByText("Recibido con diferencia").first().waitFor();
  check("it is received with a difference", true);
  check("the document shows what arrived", await card.getByText("Llegó 9: Se rompió un blíster").first().isVisible());
  await page.screenshot({ path: shots + "222-transfer-received.png", fullPage: true });
  await page.keyboard.press("Escape");

  // 5. The product card by branch.
  await page.goto(`${BASE}/productos`);
  await page.getByRole("button", { name: /Paracetamol 500 mg/ }).first().click();
  const byBranch = page.getByRole("group", { name: "Stock por sucursal" });
  await byBranch.getByRole("button", { name: "Mercado" }).click();
  await page.waitForResponse((response) => response.url().includes(`branchId=${mercado}`));
  const atMercado = await api(page, "GET", `${business}/products/${tablets}?branchId=${mercado}`);
  check("the card can show one branch", (await byBranch.getByRole("button", { name: "Mercado" }).getAttribute("aria-pressed")) === "true");
  check("the destination has what arrived", atMercado.stock === 9000 && atMercado.lots[0]?.code === "L-77", JSON.stringify(atMercado.lots));
  await page.screenshot({ path: shots + "223-card-by-branch.png", fullPage: true });

  // 6. The loss.
  const today = new Date(Date.now() - 5 * 3600 * 1000).toISOString().slice(0, 10);
  const losses = await api(page, "GET", `${business}/branches/${mercado}/reports/losses?from=${today}&to=${today}`);
  check("reports count what did not arrive", losses.valueCents === 100 && losses.reasons[0]?.reason === "TRANSFER_LOSS", JSON.stringify(losses.reasons));

  // 7. Sent and received in one step.
  await page.goto(`${BASE}/traspasos`);
  await page.getByRole("button", { name: "Nuevo traspaso" }).click();
  await form.getByLabel("Buscar producto para el traspaso").fill("parace");
  await form.getByRole("button", { name: "Paracetamol 500 mg" }).click();
  await form.getByLabel("Cantidad de Paracetamol 500 mg").fill("2");
  await form.getByRole("button", { name: "Enviado y recibido" }).click();
  await page.getByRole("dialog", { name: "Traspaso T-000002" }).getByText("Recibido").first().waitFor();
  check("the owner can send and receive in one step", true);
  await page.keyboard.press("Escape");

  // 8. On a phone.
  const phone = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });
  const small = await phone.newPage();
  watch(small);
  await small.goto(`${BASE}/ingresar`);
  await small.getByLabel("Celular").fill(`95${suffix}`);
  await small.getByLabel("Contraseña", { exact: true }).fill(PASSWORD);
  await small.getByRole("button", { name: "Ingresar", exact: true }).click();
  await small.waitForURL((url) => !url.pathname.startsWith("/ingresar"));
  await small.goto(`${BASE}/traspasos`);
  await small.getByRole("heading", { name: "Traspasos" }).waitFor();
  check("transfers fit on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "224-transfers-phone.png", fullPage: true });
  await phone.close();
});
