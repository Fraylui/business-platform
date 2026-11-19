import { chromium } from "playwright-core";
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

const BASE = process.env.JOURNEY_URL ?? "http://localhost:4173";
const shots = fileURLToPath(new URL("./screenshots/", import.meta.url));
mkdirSync(shots, { recursive: true });
const browser = await chromium.launch({ channel: "chrome", headless: true });
const results = [];
const problems = [];
const check = (name, ok, extra = "") => results.push(`${ok ? "PASS" : "FAIL"}  ${name}${extra ? " -> " + extra : ""}`);
const suffix = String(Date.now()).slice(-7);
const overflow = (page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);

async function api(page, method, path, body) {
  return page.evaluate(
    async ({ method, path, body }) => {
      if (!document.cookie.includes("XSRF-TOKEN")) await fetch("/api/v1/me");
      const csrf = decodeURIComponent(document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1] ?? "");
      const response = await fetch(`/api/v1${path}`, {
        method,
        headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": csrf, "Idempotency-Key": crypto.randomUUID() },
        body: body ? JSON.stringify(body) : undefined,
      });
      if (!response.ok) throw new Error(`${method} ${path} answered ${response.status}: ${await response.text()}`);
      const text = await response.text();
      return text ? JSON.parse(text) : null;
    },
    { method, path, body },
  );
}

try {
  const context = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  const page = await context.newPage();
  page.on("console", (message) => {
    if (message.type() === "error" && !/status of 40[139]/.test(message.text())) problems.push(message.text());
  });
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));

  await page.goto(`${BASE}/ingresar`);
  const registered = await api(page, "POST", "/onboarding/businesses", {
    tradeName: `Barbería ${suffix}`,
    districtCode: "050101",
    categoryCodes: ["barbershop"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: `91${suffix}`,
    password: "cada uno gana lo suyo",
  });
  const business = `/businesses/${registered.businessId}`;
  const branch = (await api(page, "GET", `${business}/branches`))[0].id;
  const haircut = await api(page, "POST", `${business}/products`, {
    kind: "SERVICE", name: "Corte clásico", unit: "UNIT", tracking: "NONE", requiresPrescription: false,
    presentations: [{ name: "Servicio", factor: 1000, priceCents: 2000 }],
  });
  const presentationId = (await api(page, "GET", `${business}/products/${haircut.id}`)).presentations[0].id;
  const roles = await api(page, "GET", `${business}/roles`);
  const barberRole = roles.find((role) => role.templateCode === "SERVICE_PROFESSIONAL").id;
  const barberPhone = `90${suffix}`;
  const added = await api(page, "POST", `${business}/staff`, {
    firstNames: "Luis Alberto", paternalSurname: "Tineo", maternalSurname: "Cárdenas", phone: barberPhone, roleId: barberRole, branchIds: [branch],
  });
  const barber = added.staff.personId;

  await page.goto(`${BASE}/productos`);
  await page.getByRole("button", { name: /Corte clásico/ }).first().click();
  const card = page.getByRole("dialog");
  const rules = card.getByRole("region", { name: "Comisión" });
  await rules.getByText("Sin comisión").waitFor();
  check("a new service starts without commission", true);
  await rules.getByRole("button", { name: "Cambiar" }).click();
  await rules.getByLabel("Porcentaje (%)").fill("40");
  await rules.getByRole("button", { name: "Guardar comisión" }).click();
  await rules.getByText("40 % de lo cobrado").waitFor();
  check("the commission is set right where the price is", true);
  await rules.getByRole("button", { name: "Comisión distinta para una persona" }).click();
  await rules.getByLabel("Persona").selectOption(barber);
  await rules.getByLabel("Porcentaje (%)").fill("50");
  await rules.getByRole("button", { name: "Guardar comisión" }).click();
  await rules.getByText("Luis Alberto Tineo").waitFor();
  check("one person can earn a different share", await rules.getByText("50 % de lo cobrado").isVisible());
  await page.screenshot({ path: shots + "140-commission-rules.png", fullPage: true });
  await card.getByRole("button", { name: "Cerrar" }).click();

  for (let index = 0; index < 2; index += 1) {
    await api(page, "POST", `${business}/sales`, {
      branchId: branch, payment: { method: "CASH" },
      lines: [{ productId: haircut.id, presentationId, quantity: 1000, seenPriceCents: 2000, attendedBy: barber }],
    });
  }

  await page.goto(`${BASE}/comisiones`);
  await page.getByRole("button", { name: /Luis Alberto Tineo/ }).waitFor();
  check("the team list shows what each person earned", await page.getByText("2 atenciones · le debes S/ 20.00").isVisible());
  check("the navigation fits on a laptop", (await overflow(page)) <= 0);
  await page.screenshot({ path: shots + "141-commissions-team.png", fullPage: true });
  await page.getByRole("button", { name: /Luis Alberto Tineo/ }).click();
  const person = page.getByRole("dialog", { name: "Comisiones" });
  await person.getByRole("button", { name: "Pagar comisión" }).click();
  const pay = person.getByRole("form", { name: "Pagar comisión" });
  check("the payment offers everything owed", (await pay.getByLabel("Monto (S/)").inputValue()) === "20.00");
  await pay.getByRole("button", { name: "Pagar", exact: true }).click();
  await page.getByText("Pagaste S/ 20.00 a Luis Alberto Tineo.").waitFor();
  check("a commission can be paid", true);
  const day = await api(page, "GET", `${business}/branches/${branch}/cash-day`);
  check("cash paid leaves the register", day.commissionPaymentsCents === 2000, String(day.commissionPaymentsCents));
  await person.getByRole("button", { name: "Cerrar" }).click();

  await page.getByRole("button", { name: "Cómo se calculan" }).click();
  const settings = page.getByRole("form", { name: "Cómo se calculan las comisiones" });
  await settings.getByRole("button", { name: "El precio normal" }).click();
  await settings.getByRole("button", { name: "Guardar" }).click();
  await page.getByText("Ajustes guardados. Valen para las próximas ventas.").waitFor();
  check("each business chooses how commissions are calculated", true);
  await context.close();

  const phone = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
  const small = await phone.newPage();
  await small.goto(`${BASE}/ingresar`);
  await api(small, "POST", "/auth/login", { phone: barberPhone, password: added.temporaryPassword });
  await api(small, "POST", "/auth/password", { currentPassword: added.temporaryPassword, newPassword: "mis cortes de cada dia" });
  await small.goto(`${BASE}/`);
  await small.getByLabel(/^Buscar/).waitFor();
  await small.getByRole("button", { name: "Más" }).click();
  await small.getByRole("link", { name: "Comisiones" }).click();
  await small.getByText("Llevas ganado").waitFor();
  check("each person sees what they earned", await small.getByText("S/ 20.00").first().isVisible());
  check("a person never sees the rest of the team", (await small.getByRole("region", { name: "Comisiones del equipo" }).count()) === 0);
  check("my commissions fit on a phone", (await overflow(small)) <= 0);
  await small.screenshot({ path: shots + "142-my-commissions-phone.png", fullPage: true });
  await phone.close();
} catch (error) {
  check("journey finished", false, String(error).slice(0, 400));
} finally {
  await browser.close();
}

console.log(results.join("\n"));
if (problems.length) console.log(`CONSOLE PROBLEMS:\n${problems.join("\n")}`);
const failed = results.filter((line) => line.startsWith("FAIL")).length;
console.log(`\n${results.length - failed} passed, ${failed} failed, ${problems.length} console problems`);
process.exit(failed || problems.length ? 1 : 0);
