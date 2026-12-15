// Loop 23 in the browser: a chicken shop serves table 1 with a dish that takes its ingredients and a lunch menu, the
// kitchen marks both rounds ready, the bill is printed and charged in two parts, a dish runs out for the day, a
// takeaway order gets its number, the waiter shows in the reports, and the screens fit on a phone.
import { api, BASE, check, journey, overflow, shots, suffix, watch } from "./support.mjs";

const PASSWORD = "pollos a la brasa en huamanga";

await journey(async (browser) => {
  const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  watch(page);
  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: "Pollería El Tío",
    districtCode: "050101",
    categoryCodes: ["chicken-shop"],
    ownerFirstNames: "Rosa",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `93${suffix}`,
    password: PASSWORD,
  });
  const business = `/businesses/${registered.businessId}`;

  // 1. The category brings tables, takeaway and the printed kitchen ticket; the owner adds recipes, the kitchen screen and menus.
  const abilities = await api(page, "GET", `${business}/capabilities`);
  check("a chicken shop starts with tables and takeaway", abilities.enabled.includes("TABLE_SERVICE") && abilities.enabled.includes("TAKEAWAY_ORDERS"));
  await api(page, "PUT", `${business}/capabilities`, { enabled: [...abilities.enabled, "RECIPES", "KITCHEN_SCREEN", "COMBOS", "SERVICES"] });
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;

  const product = async (kind, name, unit, priceCents, stock) => {
    const created = await api(page, "POST", `${business}/products`, {
      kind, name, unit, tracking: "NONE", requiresPrescription: false, presentations: [{ name: "Unidad", factor: 1000, priceCents }],
    });
    if (stock) await api(page, "POST", `${business}/stock-movements`, { productId: created.id, branchId: branch, action: "OPENING", ...stock });
    return created.id;
  };
  const chicken = await product("PRODUCT", "Pollo entero", "UNIT", 2500, { quantity: 10000, totalCostCents: 20000 });
  const potatoes = await product("PRODUCT", "Papa amarilla", "KILOGRAM", 400, { quantity: 20000, totalCostCents: 6000 });
  const quarter = await product("PRODUCT", "Cuarto de pollo", "UNIT", 1500);
  const soup = await product("PRODUCT", "Sopa de casa", "UNIT", 400, { quantity: 30000, totalCostCents: 15000 });
  const stew = await product("PRODUCT", "Estofado", "UNIT", 900, { quantity: 30000, totalCostCents: 45000 });
  const menu = await product("SERVICE", "Menú del día", "UNIT", 1200);

  // 2. The quarter takes its ingredients; the menu offers a starter and a main.
  const recipe = await api(page, "PUT", `${business}/products/${quarter}/recipe`, {
    lines: [{ ingredientId: chicken, quantity: 250 }, { ingredientId: potatoes, quantity: 150 }],
  });
  check("a plate costs what its ingredients cost", recipe.costCents === 545, String(recipe.costCents));
  await api(page, "PUT", `${business}/products/${menu}/combo`, {
    groups: [{ name: "Entrada", required: true, optionIds: [soup] }, { name: "Segundo", required: true, optionIds: [stew] }],
  });

  // 3. Table 1: a quarter chicken with a note, then a menu.
  await page.goto(`${BASE}/mesas`);
  await page.getByRole("button", { name: /Mesa 1/ }).first().click();
  const sheet = page.getByRole("dialog", { name: /Mesa 1/ });
  await sheet.getByPlaceholder("Buscar plato o bebida").fill("cuarto");
  await sheet.getByRole("button", { name: /Cuarto de pollo/ }).click();
  await sheet.getByPlaceholder("Nota para cocina (sin cebolla…)").fill("sin ají");
  await sheet.getByRole("button", { name: /Mandar a cocina/ }).click();
  await sheet.getByText("Nota: sin ají").waitFor();
  check("the first round reaches the kitchen with its note", true);
  check("the kitchen ticket is ready to print", await sheet.getByText(/COMANDA/).first().isVisible());
  await sheet.getByPlaceholder("Buscar plato o bebida").fill("menú");
  await sheet.getByRole("button", { name: /Menú del día/ }).click();
  await sheet.getByRole("button", { name: "Sopa de casa" }).click();
  await sheet.getByRole("button", { name: "Estofado" }).click();
  await sheet.getByRole("button", { name: "Agregar menú" }).click();
  await sheet.getByRole("button", { name: /Mandar a cocina/ }).click();
  await sheet.getByText("Sopa de casa · Estofado").waitFor();
  check("the menu goes with the choices under it", true);
  await page.screenshot({ path: shots + "230-order.png", fullPage: true });
  await page.keyboard.press("Escape");

  // 4. The kitchen sees both rounds, oldest first, and marks them ready.
  await page.goto(`${BASE}/cocina`);
  await page.getByRole("heading", { name: "Cocina" }).waitFor();
  const rounds = page.getByRole("list", { name: "Pedidos por preparar" }).getByRole("listitem").filter({ hasText: "ronda" });
  await rounds.first().waitFor();
  check("the kitchen sees the two rounds", (await rounds.count()) === 2, String(await rounds.count()));
  check("the kitchen sees the note", await page.getByText("sin ají").first().isVisible());
  await page.screenshot({ path: shots + "231-kitchen.png", fullPage: true });
  await page.getByRole("button", { name: "Listo" }).first().click();
  await page.getByRole("button", { name: "Listo" }).first().click();
  await page.getByText("Todo listo").waitFor();
  check("the kitchen finishes both rounds", true);

  // 5. The table is to be charged: the bill, then two people pay apart.
  await page.goto(`${BASE}/mesas`);
  await page.getByRole("button", { name: /Mesa 1.*Por cobrar/ }).waitFor();
  check("the table shows it is to be charged", true);
  await page.getByRole("button", { name: /Mesa 1/ }).first().click();
  await sheet.getByRole("button", { name: "Precuenta" }).click();
  await sheet.getByText("Precuenta. No es comprobante de pago.").waitFor();
  check("the bill says it is no receipt", true);
  check("the bill adds up", await sheet.getByText("S/ 27.00").first().isVisible());
  await sheet.getByRole("button", { name: "Volver a la cuenta" }).click();
  await sheet.getByRole("button", { name: "Cobrar", exact: true }).click();
  await sheet.getByLabel("Cobrar Menú del día").uncheck();
  await sheet.getByRole("button", { name: "Cobrar S/ 15.00" }).click();
  await sheet.getByText("S/ 12.00").first().waitFor();
  check("the first part is charged and the rest stays open", true);
  await sheet.getByRole("button", { name: "Cobrar", exact: true }).click();
  await sheet.getByRole("button", { name: "Cobrar S/ 12.00" }).click();
  await page.getByRole("button", { name: /Mesa 1.*Libre/ }).waitFor();
  check("charging everything frees the table", true);

  const pollo = await api(page, "GET", `${business}/products/${chicken}`);
  const sopa = await api(page, "GET", `${business}/products/${soup}`);
  check("the quarter took its chicken and the menu its soup", pollo.stock === 9750 && sopa.stock === 29000, `${pollo.stock}/${sopa.stock}`);

  // 5b. Table 2 is opened by mistake and cancelled before any dish.
  await page.getByRole("button", { name: /Mesa 2/ }).first().click();
  const mistake = page.getByRole("dialog", { name: /Mesa 2/ });
  await mistake.getByRole("button", { name: "Cancelar cuenta" }).click();
  await page.getByText("Cuenta cancelada. Mesa 2 quedó libre.").waitFor();
  await page.getByRole("button", { name: /Mesa 2.*Libre/ }).waitFor();
  check("an order opened by mistake is cancelled and frees its table", true);

  // 6. The quarter runs out for the day.
  await api(page, "PUT", `${business}/branches/${branch}/sold-out/${quarter}`);
  const catalog = await api(page, "GET", `${business}/branches/${branch}/sale-catalog?search=cuarto`);
  check("a sold out dish leaves the menu for today", catalog.items.length === 0, String(catalog.items.length));

  // 7. Takeaway with the customer's name and the day's number.
  await page.getByLabel("Nombre para llamar al cliente").fill("Luis");
  await page.getByRole("button", { name: "Para llevar" }).click();
  await page.getByRole("dialog", { name: /Para llevar N.° 1 · Luis/ }).waitFor();
  check("takeaway gets the first number of the day", true);
  await page.keyboard.press("Escape");

  // 8. The waiter in the reports.
  const today = new Intl.DateTimeFormat("en-CA", { timeZone: "America/Lima" }).format(new Date());
  const waiters = await api(page, "GET", `${business}/branches/${branch}/reports/waiters?from=${today}&to=${today}`);
  check("the reports show what the waiter served", waiters.length === 1 && waiters[0].totalCents === 2700 && waiters[0].dishes === 2, JSON.stringify(waiters));

  // 9. On a phone.
  const phone = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });
  const small = await phone.newPage();
  watch(small);
  await small.goto(`${BASE}/ingresar`);
  await small.getByLabel("Celular").fill(`93${suffix}`);
  await small.getByLabel("Contraseña", { exact: true }).fill(PASSWORD);
  await small.getByRole("button", { name: "Ingresar", exact: true }).click();
  await small.waitForURL((url) => !url.pathname.startsWith("/ingresar"));
  await small.goto(`${BASE}/mesas`);
  await small.getByRole("heading", { name: "Mesas" }).waitFor();
  check("tables fit on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "232-tables-phone.png", fullPage: true });
  await small.goto(`${BASE}/cocina`);
  await small.getByRole("heading", { name: "Cocina" }).waitFor();
  check("the kitchen fits on a phone", (await overflow(small)) <= 0);
  await phone.close();
});
