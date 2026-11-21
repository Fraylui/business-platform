// The owner finds the prices that lose money and fixes them in one tap, from a phone.
import { BASE, api, check, journey, overflow, shots, suffix, watch } from "./support.mjs";

await journey(async (browser) => {
  const context = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });
  const page = await context.newPage();
  watch(page);

  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: `Bodega Margen ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `91${suffix}`,
    password: "precios que dejan poco",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const product = async (name, priceCents, totalCostCents) => {
    const created = await api(page, "POST", `${business}/products`, {
      kind: "PRODUCT", name, unit: "UNIT", tracking: "NONE", requiresPrescription: false,
      presentations: [{ name: "Unidad", factor: 1000, priceCents }],
    });
    await api(page, "POST", `${business}/stock-movements`, { productId: created.id, branchId: branch, action: "OPENING", quantity: 10000, totalCostCents });
  };
  await product("Azúcar rubia", 400, 4200);
  await product("Aceite Primor", 950, 9000);
  await product("Galletas Soda", 100, 500);

  await page.goto(`${BASE}/productos`);
  check("Productos fits on a phone with its actions", (await overflow(page)) <= 0);
  await page.getByRole("link", { name: "Márgenes" }).click();
  await page.getByRole("heading", { name: "Márgenes" }).waitFor();
  await page.getByRole("button", { name: "Vender a S/ 5.30" }).waitFor();
  check("what loses money comes first", (await page.getByRole("listitem").filter({ hasText: "Lo vendes a" }).first().textContent())?.includes("pierdes plata") === true);
  check("good margins are not listed", !(await page.getByText("Galletas Soda").isVisible()));
  check("the margins fit on a phone", (await overflow(page)) <= 0);
  await page.screenshot({ path: shots + "176-margins-phone.png", fullPage: true });
  await page.getByRole("button", { name: "Vender a S/ 5.30" }).click();
  await page.getByText("Azúcar rubia ahora se vende a S/ 5.30").waitFor();
  check("one tap fixes the price", !(await page.getByText("pierdes plata").isVisible()));
  await context.close();
});
