// A shop owner counts the shelf from a phone, reviews what is missing and what is left over, and confirms it all at once.
import { BASE, api, check, journey, overflow, shots, suffix, watch } from "./support.mjs";

await journey(async (browser) => {
  const context = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });
  const page = await context.newPage();
  watch(page);

  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: `Bodega Conteo ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `93${suffix}`,
    password: "contar lo que hay",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const product = async (name, quantity, totalCostCents) => {
    const created = await api(page, "POST", `${business}/products`, {
      kind: "PRODUCT", name, unit: "UNIT", tracking: "NONE", requiresPrescription: false,
      presentations: [{ name: "Unidad", factor: 1000, priceCents: 500 }],
    });
    await api(page, "POST", `${business}/stock-movements`, { productId: created.id, branchId: branch, action: "OPENING", quantity, totalCostCents });
    return created.id;
  };
  const rice = await product("Arroz Costeño", 10000, 3500);
  await product("Leche Gloria", 10000, 3000);
  await product("Fideos Don Vittorio", 5000, 1500);

  await page.goto(`${BASE}/productos`);
  await page.getByRole("link", { name: "Contar la tienda" }).click();
  await page.getByLabel("Qué vas a contar").fill("Estante de abarrotes");
  await page.getByRole("button", { name: "Empezar a contar" }).click();
  await page.getByRole("heading", { name: "Estante de abarrotes" }).waitFor();
  check("the owner starts a count from Productos", await page.getByText("Faltan contar 3 productos").isVisible());

  const count = async (search, name, quantity) => {
    await page.getByPlaceholder("Busca por nombre").fill(search);
    await page.getByRole("button", { name: new RegExp(`^${name}`) }).click();
    await page.getByLabel(`Cuánto hay de ${name}`).fill(quantity);
    await page.getByRole("button", { name: "Guardar" }).click();
    await page.getByRole("status").getByText(`${name}:`).waitFor();
  };
  await count("arroz", "Arroz Costeño", "7");
  await count("gloria", "Leche Gloria", "12");
  check("progress is told in words", await page.getByText("Contaste 2 · falta 1").isVisible());
  const counted = page.getByRole("region", { name: "Contado" });
  check("what is missing shows in units and at cost", await counted.getByText("Falta 3 und").isVisible() && await counted.getByText("S/ 10.50").isVisible());
  check("what is left over shows too", await counted.getByText("Sobra 2 und").isVisible());
  check("the count fits on a phone", (await overflow(page)) <= 0);
  await page.screenshot({ path: shots + "170-stock-count.png", fullPage: true });

  await page.getByRole("button", { name: "Confirmar la toma" }).click();
  check("confirming says what will change", await page.getByText("Se ajustará el stock de 2 productos. Lo que no contaste no cambia.").isVisible());
  await page.getByRole("button", { name: "Sí, aplicar" }).click();
  await page.getByText("Listo: se ajustaron 2 productos.").waitFor();
  const detail = await api(page, "GET", `${business}/products/${rice}`);
  check("the stock now matches what was counted", detail.stock === 7000, String(detail.stock));
  check("a new count can start", await page.getByRole("button", { name: "Empezar a contar" }).isVisible());
  await context.close();
});
