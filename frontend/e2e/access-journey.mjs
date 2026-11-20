import { chromium } from "playwright-core";
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

// The signed-in frame: the side menu on a computer, the top bar on a phone.
const signedIn = (target) => target.getByRole("button", { name: /^Avisos/ }).first();
// On a phone everything else waits under "Más"; on a computer it is already in the side menu.
async function openMenu(target) {
  const more = target.getByRole("button", { name: "Más" });
  if (await more.isVisible()) await more.click();
}


const BASE = process.env.JOURNEY_URL ?? "http://localhost:4173";
const shots = fileURLToPath(new URL("./screenshots/", import.meta.url));
mkdirSync(shots, { recursive: true });
const browser = await chromium.launch({ channel: "chrome", headless: true });
const results = [];
const problems = [];
let conflictExpected = false;
const check = (name, ok, extra = "") => results.push(`${ok ? "PASS" : "FAIL"}  ${name}${extra ? " -> " + extra : ""}`);
const suffix = String(Date.now()).slice(-7);
const ownerPhone = `91${suffix}`;
const workerPhone = `92${suffix}`;
const ownerPassword = "mi bodega abre temprano";
const workerPassword = "el mostrador de la esquina";

async function open(width, height, options = {}) {
  const context = await browser.newContext({ viewport: { width, height }, hasTouch: width < 900, isMobile: width < 700, deviceScaleFactor: width < 700 ? 2 : 1, ...options });
  const page = await context.newPage();
  page.on("console", (m) => {
    if (m.type() !== "error" || /status of 40[13]/.test(m.text())) return;
    if (conflictExpected && /status of 409/.test(m.text())) return;
    problems.push(m.text());
  });
  page.on("pageerror", (e) => problems.push(`PAGEERROR ${page.url()} ${e.message}`));
  return { context, page };
}
const overflow = (page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
const dlg = (page) => page.getByRole("dialog");
const wait = (page, ms = 350) => page.waitForTimeout(ms);

try {
  const { context, page } = await open(360, 740);
  await page.goto(BASE);
  await page.waitForURL("**/ingresar");
  check("signed-out visitor is sent to login", true);
  await page.screenshot({ path: shots + "40-login-phone.png" });
  check("login no overflow", (await overflow(page)) <= 0);

  await page.getByLabel("Celular").fill("912");
  await page.getByRole("button", { name: "Ingresar" }).click();
  check("short phone rejected", await page.getByText("Escribe tu celular de 9 dígitos.").isVisible());
  await page.getByLabel("Celular").fill(ownerPhone);
  await page.getByLabel("Contraseña", { exact: true }).fill("una clave cualquiera");
  await page.getByRole("button", { name: "Ingresar" }).click();
  await page.getByText("Celular o contraseña incorrectos.").waitFor();
  check("unknown account shows a generic message", true);

  await page.getByRole("link", { name: "Regístralo" }).click();
  await page.waitForURL("**/registro");
  await page.getByRole("button", { name: "Continuar" }).click();
  check("step one validates", await page.getByText("Escribe el nombre de tu negocio.").isVisible());
  await page.getByLabel("Nombre de tu negocio").fill("Bodega Santa Rosa");
  await page.getByLabel("Distrito").selectOption("050104");
  await page.screenshot({ path: shots + "41-register-1.png" });
  await page.getByRole("button", { name: "Continuar" }).click();
  await page.getByLabel("Busca tu rubro").fill("medicinas");
  await page.getByRole("button", { name: "Botica o farmacia" }).waitFor();
  check("category search understands everyday words", (await page.getByRole("button", { name: "Calzado" }).count()) === 0);
  await page.getByLabel("Busca tu rubro").fill("");
  await page.getByRole("button", { name: "Bodega o abarrotes" }).click();
  await page.getByRole("button", { name: "Vehículos" }).click();
  await page.getByRole("button", { name: "Repuestos de motos" }).click();
  check("a closed group shows how many options are marked", await (async () => {
    await page.getByRole("button", { name: "Vehículos" }).click();
    return page.getByRole("button", { name: /Vehículos.*1 marcado/ }).isVisible();
  })());
  check("category list stays short on a phone", (await page.evaluate(() => document.documentElement.scrollHeight)) <= 1500);
  await page.screenshot({ path: shots + "42-register-2.png" });
  await page.getByRole("button", { name: "Continuar" }).click();
  await page.getByLabel("Nombres").fill("Rosa Elena");
  await page.getByLabel("Apellido paterno").fill("Quispe");
  await page.getByLabel("Apellido materno").fill("Huamán");
  await page.getByLabel("Celular").fill(ownerPhone);
  await page.getByLabel("Contraseña", { exact: true }).fill("corta");
  await page.getByRole("button", { name: "Crear mi negocio" }).click();
  check("short password rejected", await page.getByText("Usa al menos 12 caracteres.").isVisible());
  await page.getByLabel("Contraseña", { exact: true }).fill(ownerPassword);
  await page.screenshot({ path: shots + "43-register-3.png", fullPage: true });
  check("register no overflow", (await overflow(page)) <= 0);
  await page.getByRole("button", { name: "Crear mi negocio" }).click();
  await signedIn(page).waitFor({ timeout: 30000 });
  check("registration opens the business", (await page.locator("body").innerText()).includes("Bodega Santa Rosa"));
  await page.screenshot({ path: shots + "44-after-register.png" });

  await page.getByRole("region", { name: "Para empezar" }).waitFor();
  check("a new business lands on the steps to get started", await page.getByRole("link", { name: "Agregar productos" }).isVisible());

  await openMenu(page);
  await page.getByRole("link", { name: "Equipo" }).click();
  await page.getByRole("heading", { name: "Tu equipo" }).waitFor();
  await page.getByRole("button", { name: "Agregar" }).waitFor();
  await page.screenshot({ path: shots + "45-team.png" });
  check("team no overflow", (await overflow(page)) <= 0);
  await page.getByRole("button", { name: "Agregar" }).click();
  await wait(page);
  await dlg(page).getByLabel("Nombres").fill("Luis Alberto");
  await dlg(page).getByLabel("Apellido paterno").fill("Tineo");
  await dlg(page).getByLabel("Apellido materno").fill("Cárdenas");
  await dlg(page).getByLabel("Celular").fill(workerPhone);
  await page.screenshot({ path: shots + "46-add-staff.png" });
  await dlg(page).getByRole("button", { name: "Agregar" }).click();
  await page.getByText("CLAVE TEMPORAL").waitFor();
  await wait(page);
  await page.screenshot({ path: shots + "47-temporary-password.png" });
  const temporary = (await dlg(page).locator("p.font-mono.text-2xl").innerText()).trim();
  check("temporary password is delivered once", temporary.length === 16);
  await dlg(page).getByRole("button", { name: "Ya la entregué" }).click();
  await wait(page);
  check("worker appears in the team", await page.getByRole("button", { name: /Luis Alberto Tineo/ }).isVisible());

  await page.getByRole("tab", { name: "Roles" }).click();
  await wait(page);
  await page.screenshot({ path: shots + "48-roles.png" });
  check("eight starting roles", (await page.getByRole("tabpanel").count()) >= 0 && (await page.locator("section[aria-label=Roles] li").count()) === 8);
  check("owner role is locked", await page.getByRole("button", { name: /Dueño/ }).isDisabled());
  await page.getByRole("button", { name: "Crear rol" }).click();
  await wait(page);
  await dlg(page).getByLabel("Nombre del rol").fill("Vendedor de campo");
  await dlg(page).getByLabel("Puede vender y cobrar").check();
  await dlg(page).getByLabel("Descuento máximo (%)").fill("8");
  await wait(page, 200);
  await page.screenshot({ path: shots + "49-role-editor.png" });
  await dlg(page).getByRole("button", { name: "Guardar rol" }).click();
  await page.getByRole("button", { name: /Vendedor de campo/ }).waitFor();
  check("custom role is saved", true);
  await page.getByRole("button", { name: /Vendedor de campo/ }).click();
  await wait(page);
  check("custom role keeps its limit", (await dlg(page).getByLabel("Descuento máximo (%)").inputValue()) === "8");
  await dlg(page).getByRole("button", { name: "Eliminar rol" }).click();
  await wait(page, 700);
  check("custom role can be deleted", (await page.getByRole("button", { name: /Vendedor de campo/ }).count()) === 0);

  await openMenu(page);
  await page.getByRole("button", { name: "Salir" }).click();
  await page.waitForURL("**/ingresar");
  check("logout returns to login", true);
  await page.goto(`${BASE}/equipo`);
  await page.waitForURL("**/ingresar");
  check("team is closed after logout", true);

  await page.getByLabel("Celular").fill(workerPhone);
  await page.getByLabel("Contraseña", { exact: true }).fill(temporary);
  await page.getByRole("button", { name: "Ingresar" }).click();
  await page.waitForURL("**/cambiar-clave");
  check("worker must replace the temporary password", true);
  await page.screenshot({ path: shots + "50-change-password.png" });
  await page.getByLabel("Clave temporal").fill(temporary);
  await page.getByLabel("Nueva contraseña").fill(workerPassword);
  await page.getByRole("button", { name: "Guardar" }).click();
  await signedIn(page).waitFor();
  await page.goto(`${BASE}/equipo`);
  await page.getByText("Solo quien gestiona el equipo puede ver esta sección.").waitFor();
  check("cashier cannot open team management", true);
  await page.screenshot({ path: shots + "51-team-denied.png" });
  await openMenu(page);
  await page.getByRole("button", { name: "Salir" }).click();
  await page.waitForURL("**/ingresar");

  await page.getByLabel("Celular").fill(ownerPhone);
  await page.getByLabel("Contraseña", { exact: true }).fill(ownerPassword);
  await page.getByRole("button", { name: "Ingresar" }).click();
  await signedIn(page).waitFor();
  await page.goto(`${BASE}/equipo`);
  await page.getByRole("button", { name: /Luis Alberto Tineo/ }).click();
  await wait(page);
  await dlg(page).getByRole("button", { name: "Retirar del equipo" }).click();
  await dlg(page).getByRole("button", { name: "Sí, retirar" }).click();
  await page.getByText("Ya no trabajan aquí (1)").waitFor();
  check("worker can be removed", true);
  await page.getByRole("button", { name: /Rosa Elena Quispe/ }).click();
  await wait(page);
  await dlg(page).getByRole("button", { name: "Retirar del equipo" }).click();
  conflictExpected = true;
  await dlg(page).getByRole("button", { name: "Sí, retirar" }).click();
  await page.getByText("El negocio debe tener al menos un dueño.").waitFor();
  conflictExpected = false;
  check("last owner is protected in the screen", true);
  await page.screenshot({ path: shots + "52-last-owner.png" });
  await context.close();

  const desktop = await open(1366, 768);
  await desktop.page.goto(`${BASE}/ingresar`);
  await wait(desktop.page, 500);
  await desktop.page.screenshot({ path: shots + "53-login-desktop.png" });
  await desktop.page.goto(`${BASE}/registro`);
  await wait(desktop.page, 500);
  await desktop.page.screenshot({ path: shots + "54-register-desktop.png" });
  await desktop.context.close();

  const dark = await open(390, 844, { colorScheme: "dark" });
  await dark.page.goto(`${BASE}/ingresar`);
  await wait(dark.page, 500);
  await dark.page.screenshot({ path: shots + "55-login-dark.png" });
  await dark.context.close();
} catch (error) {
  results.push(`FAIL  SCRIPT STOPPED -> ${error.message.split("\n").slice(0, 5).join(" ")}`);
}

await browser.close();
console.log(results.join("\n"));
console.log("\nCONSOLE PROBLEMS:", problems.length);
console.log([...new Set(problems)].slice(0, 8).join("\n"));
console.log("FAILED:", results.filter((r) => r.startsWith("FAIL")).length, "of", results.length);
process.exitCode = results.some((result) => result.startsWith("FAIL")) ? 1 : 0;
