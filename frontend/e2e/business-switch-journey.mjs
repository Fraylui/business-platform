import { chromium } from "playwright-core";

const BASE = process.env.JOURNEY_URL ?? "http://localhost:4173";
const browser = await chromium.launch({ channel: "chrome", headless: true });
const results = [];
const problems = [];
const check = (name, ok, extra = "") => results.push(`${ok ? "PASS" : "FAIL"}  ${name}${extra ? " -> " + extra : ""}`);
const suffix = String(Date.now()).slice(-7);
const workerPhone = `93${suffix}`;
const workerPassword = "dos negocios con la misma cuenta";
const firstName = `Alfa ${suffix} Comercial del Valle de Huamanga`;
const secondName = `Beta ${suffix}`;

async function open() {
  const context = await browser.newContext({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
  const page = await context.newPage();
  page.on("console", (message) => {
    if (message.type() === "error" && !/status of 40[13]/.test(message.text())) problems.push(message.text());
  });
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));
  await page.goto(`${BASE}/ingresar`);
  return { context, page };
}

/** Calls the API from inside the page, with the same cookies and CSRF token as the screens. */
const call = (page, method, path, body) =>
  page.evaluate(
    async ({ method, path, body }) => {
      await fetch("/api/v1/me");
      const token = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/)?.[1];
      const response = await fetch(`/api/v1${path}`, {
        method,
        headers: { "Content-Type": "application/json", ...(token ? { "X-XSRF-TOKEN": decodeURIComponent(token) } : {}) },
        body: body === undefined ? undefined : JSON.stringify(body),
      });
      const text = await response.text();
      if (!response.ok) throw new Error(`${method} ${path} answered ${response.status}: ${text}`);
      return text ? JSON.parse(text) : null;
    },
    { method, path, body },
  );

async function ownerWithWorker(tradeName, ownerPhone, template) {
  const { context, page } = await open();
  const { businessId } = await call(page, "POST", "/onboarding/businesses", {
    tradeName,
    districtCode: "050101",
    categoryCodes: ["neighborhood-store"],
    ownerFirstNames: "Rosa Elena",
    ownerPaternalSurname: "Quispe",
    ownerMaternalSurname: "Huamán",
    phone: ownerPhone,
    password: "la tienda abre muy temprano",
  });
  const roles = await call(page, "GET", `/businesses/${businessId}/roles`);
  const roleId = roles.find((role) => role.templateCode === template).id;
  const added = await call(page, "POST", `/businesses/${businessId}/staff`, {
    firstNames: "Julián",
    paternalSurname: "Palomino",
    maternalSurname: "Cárdenas",
    phone: workerPhone,
    roleId,
    branchIds: [],
  });
  return { context, page, temporaryPassword: added.temporaryPassword };
}

try {
  const first = await ownerWithWorker(firstName, `94${suffix}`, "CASHIER");
  const second = await ownerWithWorker(secondName, `95${suffix}`, "ADMINISTRATOR");

  await first.page.goto(`${BASE}/equipo`);
  await first.page.getByRole("heading", { name: "Tu equipo" }).waitFor();
  check("a person with one business sees no selector", (await first.page.getByLabel("Negocio activo").count()) === 0);

  const { page } = await open();
  await call(page, "POST", "/auth/login", { phone: workerPhone, password: first.temporaryPassword });
  await call(page, "POST", "/auth/password", { currentPassword: first.temporaryPassword, newPassword: workerPassword });

  await page.goto(`${BASE}/equipo`);
  const selector = page.getByLabel("Negocio activo");
  await selector.waitFor();
  check("a person with two businesses can choose", (await selector.locator("option").count()) === 2);
  await page.getByText("Solo quien gestiona el equipo").waitFor();
  check("the first business applies its own permissions", true);
  check("a long business name fits on a phone", (await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)) <= 0);

  const chosen = await selector.locator("option", { hasText: secondName }).getAttribute("value");
  await selector.selectOption(chosen);
  await page.getByRole("tab", { name: "Personal" }).waitFor();
  check("changing business applies its permissions", (await page.getByText("Solo quien gestiona el equipo").count()) === 0);

  await page.reload();
  await page.getByRole("tab", { name: "Personal" }).waitFor();
  check("the choice survives a reload", (await page.getByLabel("Negocio activo").inputValue()) === chosen);

  await page.evaluate(() => window.localStorage.setItem("active-business", "00000000-0000-0000-0000-000000000000"));
  await page.reload();
  await page.getByText("Solo quien gestiona el equipo").waitFor();
  check("a business the person left falls back to the first", true);

  await first.context.close();
  await second.context.close();
} catch (error) {
  results.push(`FAIL  SCRIPT STOPPED -> ${error.message.split("\n").slice(0, 5).join(" ")}`);
}

await browser.close();
console.log(results.join("\n"));
console.log("\nCONSOLE PROBLEMS:", problems.length);
console.log([...new Set(problems)].slice(0, 8).join("\n"));
const failed = results.filter((line) => line.startsWith("FAIL")).length;
console.log(`FAILED: ${failed} of ${results.length}`);
process.exitCode = failed > 0 || problems.length > 0 ? 1 : 0;
