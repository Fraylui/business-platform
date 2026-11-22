// Loop 18 in the browser: the platform's operator finds a shop, records its payment, turns on an extra, suspends it and
// brings it back; the shop's owner sees the notice; anyone else is told the panel does not exist.
import { api, BASE, check, journey, overflow, shots, suffix, watch } from "./support.mjs";

const PLATFORM = process.env.PLATFORM_URL ?? "http://localhost:8080";
const register = (page, tradeName, phone) =>
  api(page, "POST", "/onboarding/businesses", {
    tradeName,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Carmen",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone,
    password: "el panel de la plataforma",
  });

await journey(async (browser) => {
  const shopContext = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  const shop = await shopContext.newPage();
  await shop.goto(`${BASE}/ingresar`);
  const shopPhone = `96${suffix}`;
  await register(shop, "Bodega Carmencita", shopPhone);

  await shop.goto(`${BASE}/panel`);
  await shop.getByText("Página no encontrada").waitFor();
  check("for a shop owner the panel does not exist", true);
  // That 404 is the answer we want; from here on the shop's console must stay clean.
  watch(shop);

  const operatorContext = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  const panel = await operatorContext.newPage();
  watch(panel);
  await panel.goto(`${BASE}/ingresar`);
  const operatorPhone = `97${suffix}`;
  await register(panel, "Mi plataforma", operatorPhone);
  const made = await fetch(`${PLATFORM}/local/operators/${operatorPhone}`, { method: "POST" });
  check("the platform makes an operator", made.status === 204, String(made.status));

  await panel.goto(`${BASE}/cuenta`);
  await panel.getByRole("link", { name: "Panel interno" }).click();
  await panel.getByRole("region", { name: "Cifras" }).waitFor();
  check("the operator reaches the panel from the account", true);
  await panel.screenshot({ path: shots + "180-panel-overview.png", fullPage: true });

  await panel.getByRole("button", { name: "Negocios" }).click();
  await panel.getByLabel("Buscar negocio, dueño o celular").fill(shopPhone);
  await panel.getByRole("button", { name: /Bodega Carmencita/ }).click();
  await panel.getByRole("heading", { name: "Bodega Carmencita" }).waitFor();
  check("a new shop starts on trial", await panel.getByText("Prueba", { exact: true }).first().isVisible());

  await panel.getByLabel("N.° de operación").fill("00123456");
  await panel.getByRole("button", { name: "Registrar pago" }).click();
  await panel.getByText("Pago registrado.").waitFor();
  check("a payment brings the shop up to date", await panel.getByText("Al día", { exact: true }).first().isVisible());
  check("the payment is listed", await panel.getByText(/Yape · Op\. 00123456/).isVisible());

  await panel.getByRole("switch", { name: /Facturación electrónica/ }).click();
  await panel.getByText("Extra activado.").waitFor();
  check("an extra is turned on", (await panel.getByRole("switch", { name: /Facturación electrónica/ }).getAttribute("aria-checked")) === "true");

  await panel.getByLabel("Motivo").fill("Prueba de suspensión");
  await panel.getByRole("button", { name: "Suspender negocio" }).click();
  await panel.getByRole("button", { name: "Sí, suspender" }).click();
  await panel.getByText("Negocio suspendido.").waitFor();
  check("the shop is suspended", await panel.getByText("Suspendido", { exact: true }).first().isVisible());
  await panel.screenshot({ path: shots + "181-panel-business.png", fullPage: true });

  // The shop's own screen loads its notice; its other calls are refused while held, as expected.
  const refused = [];
  shop.on("response", (response) => response.status() === 403 && refused.push(response.url()));
  await shop.goto(`${BASE}/ajustes`);
  await shop.getByRole("alert").filter({ hasText: "suspendido" }).waitFor();
  check("the shop's people are told it is suspended and how to pay", true);
  check("while held the shop's data is refused", refused.length > 0);

  await panel.getByRole("button", { name: "Reactivar negocio" }).click();
  await panel.getByText("Negocio reactivado.").waitFor();
  await shop.reload();
  await shop.getByRole("heading", { name: "Ajustes" }).first().waitFor();
  check("once released the notice is gone", (await shop.getByRole("alert").filter({ hasText: "suspendido" }).count()) === 0);

  const phone = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true, storageState: await operatorContext.storageState() });
  const small = await phone.newPage();
  await small.goto(`${BASE}/panel`);
  await small.getByRole("region", { name: "Cifras" }).waitFor();
  check("the panel fits on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "182-panel-phone.png", fullPage: true });
  await phone.close();
  await shopContext.close();
  await operatorContext.close();
});
