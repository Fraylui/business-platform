import { chromium } from "playwright-core";
import { readFileSync } from "node:fs";
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

// The signed-in frame: the side menu on a computer, the top bar on a phone.
const signedIn = (target) => target.getByRole("button", { name: /^Avisos/ }).first();
// On a phone everything else waits under "Más"; on a computer it is already in the side menu.
async function openMenu(target) {
  const more = target.getByRole("button", { name: "Más" });
  if (await more.isVisible()) await more.click();
}


const BASE = "http://localhost:4173";
const shots = fileURLToPath(new URL("./screenshots/", import.meta.url));
mkdirSync(shots, { recursive: true });
const serverLog = process.env.BACKEND_LOG;
if (!serverLog) throw new Error("Set BACKEND_LOG to the file that receives the output of backend/local.cmd");
const browser = await chromium.launch({ channel: "chrome", headless: true });
const results = [];
const problems = [];
const check = (name, ok, extra = "") => results.push(`${ok ? "PASS" : "FAIL"}  ${name}${extra ? " -> " + extra : ""}`);
const suffix = String(Date.now()).slice(-7);
const ownerPhone = `93${suffix}`;
const workerPhone = `94${suffix}`;
const email = `dueno-${suffix}@ejemplo.test`;
const firstPassword = "mi bodega abre temprano";
const secondPassword = "la tienda cierra muy tarde";

const context = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true, deviceScaleFactor: 2 });
const page = await context.newPage();
page.on("console", (m) => {
  if (m.type() === "error" && !/status of (400|401|403|409)/.test(m.text())) problems.push(m.text());
});
page.on("pageerror", (e) => problems.push(`PAGEERROR ${e.message}`));
const wait = (ms = 350) => page.waitForTimeout(ms);
const dlg = () => page.getByRole("dialog");

async function linkFor(address, path) {
  for (let attempt = 0; attempt < 40; attempt += 1) {
    const log = readFileSync(serverLog, "utf8");
    const blocks = log.split("[CORREO LOCAL]").filter((block) => block.includes(`Para: ${address}`) && block.includes(path));
    const match = blocks.at(-1)?.match(/http:\/\/localhost:4173\/[^\s]+/);
    if (match) return match[0];
    await page.waitForTimeout(250);
  }
  throw new Error(`No local mail for ${path}`);
}

try {
  await page.goto(`${BASE}/registro`);
  await page.getByLabel("Nombre de tu negocio").fill("Ferretería El Clavo");
  await page.getByLabel("Distrito").selectOption("050101");
  await page.getByRole("button", { name: "Continuar" }).click();
  await page.getByRole("button", { name: "Ferretería" }).click();
  await page.getByRole("button", { name: "Continuar" }).click();
  await page.getByLabel("Nombres").fill("Julián");
  await page.getByLabel("Apellido paterno").fill("Palomino");
  await page.getByLabel("Apellido materno").fill("Cárdenas");
  await page.getByLabel("Celular").fill(ownerPhone);
  await page.getByLabel("Contraseña", { exact: true }).fill(firstPassword);
  await page.getByLabel("Correo (opcional)").fill(email);
  await page.getByRole("button", { name: "Crear mi negocio" }).click();
  await signedIn(page).waitFor({ timeout: 30000 });
  check("registration accepts an optional email", true);

  await openMenu(page);
  await page.getByRole("link", { name: "Mi cuenta" }).click();
  await page.getByRole("heading", { name: "Mi cuenta" }).waitFor();
  check("email stays unconfirmed until the link is opened", await page.getByText("Sin confirmar").isVisible());
  await page.screenshot({ path: shots + "60-account.png", fullPage: true });

  await page.goto(await linkFor(email, "/verificar-correo"));
  await wait();
  await page.screenshot({ path: shots + "61-confirm-email.png" });
  await page.getByRole("button", { name: "Confirmar correo" }).click();
  await page.getByText("Correo confirmado").waitFor();
  check("email can be confirmed", true);
  await page.goto(`${BASE}/cuenta`);
  await page.getByText(email).waitFor();
  check("confirmed email appears in the account", true);

  await openMenu(page);
  await page.getByRole("link", { name: "Equipo" }).click();
  await page.getByRole("button", { name: "Agregar" }).click();
  await wait();
  await dlg().getByLabel("Nombres").fill("Edson");
  await dlg().getByLabel("Apellido paterno").fill("Tineo");
  await dlg().getByLabel("Apellido materno").fill("Rojas");
  await dlg().getByLabel("Celular").fill(workerPhone);
  await dlg().getByRole("button", { name: "Agregar" }).click();
  await page.getByText("CLAVE TEMPORAL").waitFor();
  const firstTemporary = (await dlg().locator("p.font-mono.text-2xl").innerText()).trim();
  await dlg().getByRole("button", { name: "Ya la entregué" }).click();
  await wait();
  await page.getByRole("button", { name: /Edson Tineo/ }).click();
  await wait();
  await dlg().getByRole("button", { name: "Generar clave temporal" }).click();
  await page.screenshot({ path: shots + "62-generate-temporary.png" });
  await dlg().getByRole("button", { name: "Sí, generar" }).click();
  await page.getByText("CLAVE TEMPORAL").waitFor();
  const secondTemporary = (await dlg().locator("p.font-mono.text-2xl").innerText()).trim();
  check("owner can generate a new temporary password", secondTemporary.length === 16 && secondTemporary !== firstTemporary);
  await dlg().getByRole("button", { name: "Ya la entregué" }).click();
  await wait();
  await page.getByRole("button", { name: /Julián Palomino/ }).click();
  await wait();
  check("owner accounts do not offer a temporary password", (await dlg().getByRole("button", { name: "Generar clave temporal" }).count()) === 0);
  await page.keyboard.press("Escape");
  await wait();

  await openMenu(page);
  await page.getByRole("button", { name: "Salir" }).click();
  await page.waitForURL("**/ingresar");
  await page.getByLabel("Celular").fill(workerPhone);
  await page.getByLabel("Contraseña", { exact: true }).fill(firstTemporary);
  await page.getByRole("button", { name: "Ingresar" }).click();
  await page.getByText("Celular o contraseña incorrectos.").waitFor();
  check("the previous temporary password stops working", true);
  await page.getByLabel("Contraseña", { exact: true }).fill(secondTemporary);
  await page.getByRole("button", { name: "Ingresar" }).click();
  await page.waitForURL("**/cambiar-clave");
  check("the new temporary password works", true);
  await context.clearCookies();

  await page.goto(`${BASE}/ingresar`);
  await page.getByRole("link", { name: "Olvidé mi contraseña" }).click();
  await page.waitForURL("**/recuperar");
  await page.getByLabel("Celular").fill(ownerPhone);
  await page.getByRole("button", { name: "Enviar enlace" }).click();
  await page.getByText("Revisa tu correo").waitFor();
  await page.screenshot({ path: shots + "63-recover-sent.png" });
  check("recovery shows a neutral confirmation", true);

  const resetLink = await linkFor(email, "/recuperar-clave");
  await page.goto(resetLink);
  await page.getByLabel("Nueva contraseña").fill(secondPassword);
  await page.getByLabel("Repite la contraseña").fill("otra frase distinta aqui");
  await page.getByRole("button", { name: "Guardar" }).click();
  check("mismatched passwords are caught", await page.getByText("Las contraseñas no coinciden.").isVisible());
  await page.screenshot({ path: shots + "64-reset-password.png" });
  const referrer = await page.locator('meta[name="referrer"]').getAttribute("content");
  check("recovery page sends no referrer", referrer === "no-referrer", String(referrer));
  await page.getByLabel("Repite la contraseña").fill(secondPassword);
  await page.getByRole("button", { name: "Guardar" }).click();
  await page.getByText("Contraseña cambiada").waitFor();
  check("password can be replaced from the link", true);

  await page.goto(resetLink);
  await page.getByLabel("Nueva contraseña").fill("una frase mas para probar");
  await page.getByLabel("Repite la contraseña").fill("una frase mas para probar");
  await page.getByRole("button", { name: "Guardar" }).click();
  await page.getByText("Este enlace ya no sirve. Pide uno nuevo.").waitFor();
  check("a recovery link works only once", true);

  await page.goto(`${BASE}/ingresar`);
  await page.getByLabel("Celular").fill(ownerPhone);
  await page.getByLabel("Contraseña", { exact: true }).fill(secondPassword);
  await page.getByRole("button", { name: "Ingresar" }).click();
  await signedIn(page).waitFor();
  check("the new password opens the account", true);
  await page.screenshot({ path: shots + "65-signed-in-bar.png" });
  await openMenu(page);
  await page.getByRole("link", { name: "Mi cuenta" }).click();
  await page.getByRole("heading", { name: "Mi cuenta" }).waitFor();
  const nextEmail = `nuevo-${suffix}@ejemplo.test`;
  await page.getByLabel("Correo", { exact: true }).fill(nextEmail);
  await page.getByLabel("Tu contraseña actual").fill("una clave que no es la correcta");
  await page.getByRole("button", { name: "Enviar enlace" }).click();
  await page.getByText("La contraseña no es correcta.").waitFor();
  check("changing the email requires the current password", true);
  await page.getByLabel("Tu contraseña actual").fill(secondPassword);
  await page.getByRole("button", { name: "Enviar enlace" }).click();
  await page.getByText(`Enviamos un enlace a ${nextEmail}`).waitFor();
  check("a new email waits for its own confirmation", await page.getByText(email, { exact: true }).isVisible());
  await page.screenshot({ path: shots + "66-account-email-sent.png", fullPage: true });
  check("no horizontal overflow", (await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)) <= 0);
} catch (error) {
  results.push(`FAIL  SCRIPT STOPPED -> ${error.message.split("\n").slice(0, 5).join(" ")}`);
  await page.screenshot({ path: shots + "69-failure.png" }).catch(() => undefined);
}

await browser.close();
console.log(results.join("\n"));
console.log("\nCONSOLE PROBLEMS:", problems.length);
console.log([...new Set(problems)].slice(0, 8).join("\n"));
console.log("FAILED:", results.filter((r) => r.startsWith("FAIL")).length, "of", results.length);
process.exitCode = results.some((result) => result.startsWith("FAIL")) ? 1 : 0;
