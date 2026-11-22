// Loop 15 in the browser: a rule that tells the owner, a custom field on a product, a connected system, and a sales
// screen that updates by itself when a sale happens elsewhere.
import { api, BASE, check, journey, suffix, watch } from "./support.mjs";

await journey(async (browser) => {
  const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  watch(page);
  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: "Boutique Inti",
    districtCode: "050101",
    categoryCodes: ["clothing"],
    ownerFirstNames: "Inti",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Rojas",
    phone: `95${suffix}`,
    password: "una plataforma de prueba",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const product = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT",
    name: "Casaca jean",
    unit: "UNIT",
    tracking: "NONE",
    requiresPrescription: false,
    presentations: [{ name: "Unidad", factor: 1000, priceCents: 12000 }],
  });
  const detail = await api(page, "GET", `${business}/products/${product.id}`);
  await api(page, "POST", `${business}/stock-movements`, { productId: product.id, branchId: branch, action: "OPENING", quantity: 10000 });
  const sell = () =>
    api(page, "POST", `${business}/sales`, {
      branchId: branch,
      payment: { method: "CASH" },
      lines: [{ productId: product.id, presentationId: detail.presentations[0].id, quantity: 1000, seenPriceCents: 12000 }],
    });

  // Rules: turn one on from its template, with the owner's own amount.
  await page.goto(`${BASE}/ajustes`);
  const rules = page.getByRole("region", { name: "Reglas automáticas" });
  await rules.getByLabel("Ventas mayores a (soles)").fill("100");
  await rules.locator("div").filter({ hasText: /^Venta grande/ }).getByRole("button", { name: "Activar" }).click();
  await rules.getByText("Cuando haya una venta y el monto sea mayor a S/ 100.00, avísame.").waitFor();
  check("a template becomes a rule read as one sentence", true);

  // Custom fields: a season list, filled on the product card.
  const fields = page.getByRole("region", { name: "Datos propios" });
  await fields.getByLabel("Nombre").fill("Temporada");
  await fields.getByRole("button", { name: "Lista" }).click();
  await fields.getByRole("textbox", { name: /Opciones/ }).fill("Verano, Invierno");
  await fields.getByRole("button", { name: "Agregar" }).click();
  await fields.getByText("Lista: Verano, Invierno").waitFor();
  check("a custom list field is added", true);

  // Connections: the signing key is shown once.
  const hooks = page.getByRole("region", { name: "Conexiones" });
  await hooks.getByLabel("Dirección (https://…)").fill("https://hooks.example.com/darrev");
  await hooks.getByRole("button", { name: "Conectar" }).click();
  await hooks.getByText("Guarda esta clave ahora").waitFor();
  check("a connected system shows its key once", (await hooks.locator("code").textContent())?.startsWith("whsec_") === true);
  await page.screenshot({ path: "e2e/screenshots/platform-settings.png", fullPage: true });

  await page.goto(`${BASE}/productos`);
  await page.getByText("Casaca jean").first().click();
  const own = page.getByRole("region", { name: "Datos propios" });
  await own.getByRole("button", { name: "Cambiar" }).click();
  await own.getByRole("button", { name: "Invierno" }).click();
  await own.getByRole("button", { name: "Guardar" }).click();
  await own.getByText("Invierno").waitFor();
  check("the product keeps its season", true);

  // Live: the day's sales update while the page stays open.
  await page.goto(`${BASE}/ventas`);
  await page.getByText(/0 ventas|Aún no hay ventas|Sin ventas/).first().waitFor({ timeout: 10000 }).catch(() => undefined);
  const before = await page.locator("main").textContent();
  await sell();
  const updated = await page
    .waitForFunction((text) => !document.querySelector("main")?.textContent?.includes("S/ 0.00") || document.querySelector("main")?.textContent !== text, before, { timeout: 15000 })
    .then(() => true)
    .catch(() => false);
  check("the sales screen updates by itself after a sale elsewhere", updated && (await page.locator("main").textContent())?.includes("120.00") === true);

  // The rule told the owner, with the amount, inside Avisos.
  let told = false;
  for (let attempt = 0; attempt < 10 && !told; attempt++) {
    await page.goto(`${BASE}/avisos`);
    told = await page.getByRole("region", { name: "Lo que avisaron tus reglas" }).getByText("Venta de S/ 120.00 en efectivo.").isVisible().catch(() => false);
    if (!told) await page.waitForTimeout(1000);
  }
  check("the rule left its notice in Avisos", told);
  await page.screenshot({ path: "e2e/screenshots/platform-alerts.png", fullPage: true });
});
