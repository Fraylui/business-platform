import { chromium } from "playwright-core";
import { createHmac } from "node:crypto";

// The signed-in frame: the side menu on a computer, the top bar on a phone.
const signedIn = (target) => target.getByRole("button", { name: /^Avisos/ }).first();
// On a phone everything else waits under "Más"; on a computer it is already in the side menu.
async function openMenu(target) {
  const more = target.getByRole("button", { name: "Más" });
  if (await more.isVisible()) await more.click();
}


const BASE = process.env.JOURNEY_URL ?? "http://localhost:4173";
const browser = await chromium.launch({ channel: "chrome", headless: true });
const results = [];
const problems = [];
const check = (name, ok, extra = "") => results.push(`${ok ? "PASS" : "FAIL"}  ${name}${extra ? " -> " + extra : ""}`);
const suffix = String(Date.now()).slice(-7);
const phone = `96${suffix}`;
const password = "mi segundo paso protege la caja";

function decodeBase32(text) {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  const bytes = [];
  let buffer = 0;
  let bits = 0;
  for (const character of text) {
    buffer = (buffer << 5) | alphabet.indexOf(character);
    bits += 5;
    if (bits >= 8) {
      bits -= 8;
      bytes.push((buffer >> bits) & 255);
      buffer &= (1 << bits) - 1;
    }
  }
  return Buffer.from(bytes);
}

function totp(secret, stepsAgo = 0) {
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30000) - stepsAgo));
  const hash = createHmac("sha1", decodeBase32(secret)).update(counter).digest();
  const offset = hash[hash.length - 1] & 15;
  return String((hash.readUInt32BE(offset) & 0x7fffffff) % 1000000).padStart(6, "0");
}

const context = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
const page = await context.newPage();
page.on("console", (message) => {
  if (message.type() === "error" && !/status of 40[13]/.test(message.text())) problems.push(message.text());
});
page.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));

const signIn = async () => {
  await page.goto(`${BASE}/ingresar`);
  await page.getByLabel("Celular").fill(phone);
  await page.getByLabel("Contraseña", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Ingresar" }).click();
  await page.getByLabel("Código de 6 dígitos").waitFor();
};
const signOut = async () => {
  await openMenu(page);
  await page.getByRole("button", { name: "Salir" }).click();
  await page.waitForURL("**/ingresar");
};

try {
  await page.goto(`${BASE}/ingresar`);
  await page.evaluate(
    async (body) => {
      const response = await fetch("/api/v1/onboarding/businesses", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) });
      if (!response.ok) throw new Error(`Registration answered ${response.status}`);
    },
    {
      tradeName: `Bodega Segura ${suffix}`,
      districtCode: "050101",
      categoryCodes: ["neighborhood-store"],
      ownerFirstNames: "Rosa Elena",
      ownerPaternalSurname: "Quispe",
      ownerMaternalSurname: "Huamán",
      phone,
      password,
    },
  );

  await page.goto(`${BASE}/cuenta`);
  await page.getByText("Sin activar").waitFor();
  await page.getByRole("button", { name: "Activar verificación" }).click();
  await page.getByLabel("Confirma tu contraseña", { exact: true }).fill("una clave equivocada");
  await page.getByRole("button", { name: "Continuar" }).click();
  await page.getByText("La contraseña no es correcta.").waitFor();
  check("activation asks for the password", true);

  await page.getByLabel("Confirma tu contraseña", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Continuar" }).click();
  const key = await page.getByLabel("Clave para tu aplicación").innerText();
  check("the phone offers to open the authenticator", await page.getByRole("link", { name: "Abrir en mi aplicación" }).isVisible());

  await page.getByLabel("Código de 6 dígitos").fill("000000");
  await page.getByRole("button", { name: "Activar", exact: true }).click();
  await page.getByText("El código no es correcto.").waitFor();
  check("a wrong code does not activate it", true);

  await page.getByLabel("Código de 6 dígitos").fill(totp(key, 1));
  await page.getByRole("button", { name: "Activar", exact: true }).click();
  const list = page.getByRole("list", { name: "Códigos de recuperación" });
  await list.waitFor();
  const recoveryCodes = await list.getByRole("listitem").allInnerTexts();
  check("activation shows ten recovery codes", recoveryCodes.length === 10);
  check("recovery codes fit on a phone", (await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)) <= 0);
  await page.getByRole("button", { name: "Ya los guardé" }).click();
  await page.getByText("Activada", { exact: true }).waitFor();
  check("the account shows it is active", true);

  await signOut();
  await signIn();
  check("the password alone is not enough", page.url().includes("/ingresar"));
  await page.getByLabel("Código de 6 dígitos").fill(totp(key));
  await page.getByRole("button", { name: "Verificar" }).click();
  await signedIn(page).waitFor({ timeout: 30000 });
  check("the code from the application opens the session", true);

  await signOut();
  await signIn();
  await page.getByRole("button", { name: "Perdí mi teléfono" }).click();
  await page.getByLabel("Código de recuperación").fill(recoveryCodes[0]);
  await page.getByRole("button", { name: "Verificar" }).click();
  await signedIn(page).waitFor({ timeout: 30000 });
  check("a recovery code opens the session", true);

  await page.goto(`${BASE}/cuenta`);
  await page.getByRole("button", { name: "Desactivar verificación" }).click();
  await page.getByLabel("Confirma tu contraseña", { exact: true }).fill(password);
  await page.getByLabel("Código de tu aplicación o de recuperación").fill(recoveryCodes[1]);
  await page.getByRole("button", { name: "Desactivar", exact: true }).click();
  await page.getByText("Sin activar").waitFor();
  check("it can be turned off with password and code", true);
} catch (error) {
  results.push(`FAIL  SCRIPT STOPPED -> ${error.message.split("\n").slice(0, 5).join(" ")}`);
}

await browser.close();
console.log(results.join("\n"));
console.log("\nCONSOLE PROBLEMS:", problems.length);
console.log([...new Set(problems)].slice(0, 8).join("\n"));
const failed = results.filter((line) => line.startsWith("FAIL ")).length;
console.log(`FAILED: ${failed} of ${results.length}`);
process.exitCode = failed > 0 || problems.length > 0 ? 1 : 0;
