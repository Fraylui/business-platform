// Loop 20 in the browser: a barbershop books a customer with its barber in a free slot, reminds them by WhatsApp,
// marks them arrived and charges the appointment; the agenda fits on a phone.
import { api, BASE, check, journey, overflow, shots, suffix, watch } from "./support.mjs";

const PASSWORD = "la agenda de la barberia";

await journey(async (browser) => {
  const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  watch(page);
  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: "Barbería Don Lucho",
    districtCode: "050101",
    categoryCodes: ["barbershop"],
    ownerFirstNames: "Luis",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `98${suffix}`,
    password: PASSWORD,
  });
  const business = `/businesses/${registered.businessId}`;
  const service = (name, priceCents) =>
    api(page, "POST", `${business}/products`, {
      kind: "SERVICE", name, unit: "UNIT", tracking: "NONE", requiresPrescription: false,
      presentations: [{ name: "Servicio", factor: 1000, priceCents }],
    });
  await service("Corte clásico", 2500);
  await service("Perfilado de barba", 1500);

  await page.goto(`${BASE}/agenda`);
  await page.getByRole("heading", { name: "Agenda" }).waitFor();
  check("a barbershop has its agenda in the menu", await page.getByRole("link", { name: "Agenda" }).first().isVisible());
  check("the agenda can look at the days ahead", await page.getByRole("button", { name: "Día siguiente" }).isEnabled());

  await page.getByRole("button", { name: "Nueva cita" }).click();
  const drawer = page.getByRole("dialog", { name: "Nueva cita" });
  await drawer.getByLabel("Cliente").fill("Pedro Ramos");
  await drawer.getByLabel("Celular").fill("987654321");
  await drawer.getByRole("button", { name: /Corte clásico/ }).click();
  await drawer.getByRole("button", { name: /Perfilado de barba/ }).click();
  // Tomorrow, so the hours never run out while the journey runs.
  const tomorrow = new Date(Date.now() + 24 * 3600 * 1000 - 5 * 3600 * 1000).toISOString().slice(0, 10);
  await drawer.getByLabel("Día").fill(tomorrow);
  const firstSlot = drawer.getByRole("radiogroup", { name: "Hora" }).getByRole("radio").first();
  await firstSlot.click();
  await drawer.getByRole("button", { name: /Agendar a las/ }).click();

  const detail = page.getByRole("dialog", { name: "Cita" });
  await detail.getByText("Pedro Ramos").waitFor();
  check("the appointment is booked and shown", true);
  check("it adds up both services", await detail.getByText("S/ 40.00").first().isVisible());
  const reminder = await detail.getByRole("link", { name: "Recordar por WhatsApp" }).getAttribute("href");
  check("the reminder is a WhatsApp message ready to send", Boolean(reminder?.startsWith("https://wa.me/51987654321?text=Hola%20Pedro")), reminder ?? "");
  await page.keyboard.press("Escape");
  check("the agenda shows it in the barber's column", await page.getByRole("button", { name: /Pedro Ramos/ }).first().isVisible());
  await page.screenshot({ path: shots + "200-agenda.png", fullPage: true });

  await page.getByRole("button", { name: /Pedro Ramos/ }).first().click();
  await page.getByRole("dialog", { name: "Cita" }).getByRole("button", { name: "Llegó" }).click();
  await page.getByRole("dialog", { name: "Cita" }).getByText(/· Llegó/).waitFor();
  check("the customer is marked as arrived", true);
  await page.getByRole("dialog", { name: "Cita" }).getByRole("button", { name: "Cobrar S/ 40.00" }).click();
  await page.getByRole("dialog", { name: "Cita" }).getByText(/Cobrada en la venta/).waitFor();
  check("charging the appointment records the sale", true);
  await page.screenshot({ path: shots + "201-agenda-charged.png", fullPage: true });

  const phone = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
  const small = await phone.newPage();
  await small.goto(`${BASE}/ingresar`);
  await small.getByLabel("Celular").fill(`98${suffix}`);
  await small.getByLabel("Contraseña", { exact: true }).fill(PASSWORD);
  await small.getByRole("button", { name: "Ingresar", exact: true }).click();
  await small.waitForURL((url) => !url.pathname.startsWith("/ingresar"));
  await small.goto(`${BASE}/agenda`);
  await small.getByRole("heading", { name: "Agenda" }).waitFor();
  check("the agenda fits on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "202-agenda-phone.png", fullPage: true });
  await phone.close();
});
