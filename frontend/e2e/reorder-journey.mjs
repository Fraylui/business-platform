// The owner sees what to buy again, grouped by supplier, and sends the order by WhatsApp.
import { BASE, api, check, journey, overflow, shots, suffix, watch } from "./support.mjs";

await journey(async (browser) => {
  const context = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  const page = await context.newPage();
  watch(page);

  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: `Bodega Pedidos ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `92${suffix}`,
    password: "pedir lo que falta",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const supplier = await api(page, "POST", `${business}/suppliers`, {
    kind: "COMPANY", name: { legalName: "Distribuidora Andina S.A.C.", tradeName: "Andina" }, phone: "987654321", creditDays: 15,
  });
  const created = await api(page, "POST", `${business}/products`, {
    kind: "PRODUCT", name: "Leche Gloria", unit: "UNIT", tracking: "NONE", requiresPrescription: false,
    presentations: [{ name: "Lata", factor: 1000, priceCents: 500 }, { name: "Caja x12", factor: 12000, priceCents: 5500 }],
  });
  const detail = await api(page, "GET", `${business}/products/${created.id}`);
  const [can, box] = detail.presentations;
  await api(page, "POST", `${business}/purchases`, {
    branchId: branch, supplierId: supplier.id, payment: { method: "CASH", amountCents: 9600 },
    lines: [{ productId: created.id, presentationId: box.id, quantity: 2000, totalCents: 9600 }],
  });
  await api(page, "POST", `${business}/sales`, {
    branchId: branch, payment: { method: "CASH" },
    lines: [{ productId: created.id, presentationId: can.id, quantity: 14000, seenPriceCents: 500 }],
  });

  await page.goto(`${BASE}/compras`);
  await page.getByRole("tab", { name: "Qué pedir" }).click();
  await page.getByText("No hace falta pedir nada").waitFor();
  check("two weeks need nothing when stock lasts twenty days", true);
  await page.getByRole("button", { name: "30 días" }).click();
  const andina = page.getByRole("region", { name: "Andina" });
  await andina.waitFor();
  check("the order is grouped by the supplier it was bought from", await andina.getByText("Leche Gloria").isVisible());
  check("it asks for whole packs", await andina.getByText("1 × Caja x12").isVisible());
  check("it says how long the stock lasts", await andina.getByText("Alcanza para 20 días").isVisible());
  const link = await andina.getByRole("link", { name: "Pedir por WhatsApp" }).getAttribute("href");
  check("the order goes to the supplier's WhatsApp, written", Boolean(link?.startsWith("https://wa.me/51987654321?text=") && decodeURIComponent(link).includes("1 × Caja x12 de Leche Gloria")));
  check("the screen fits on a laptop", (await overflow(page)) <= 0);
  await page.screenshot({ path: shots + "175-reorder.png", fullPage: true });
  await context.close();
});
