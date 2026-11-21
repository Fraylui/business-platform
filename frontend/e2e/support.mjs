// What every journey shares: the browser, the checks, the call to the API from the signed-in page and the final report.
import { chromium } from "playwright-core";
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

export const BASE = process.env.JOURNEY_URL ?? "http://localhost:4173";
export const shots = fileURLToPath(new URL("./screenshots/", import.meta.url));
mkdirSync(shots, { recursive: true });
export const suffix = String(Date.now()).slice(-7);

const results = [];
const problems = [];

export const check = (name, ok, extra = "") => results.push(`${ok ? "PASS" : "FAIL"}  ${name}${extra ? " -> " + extra : ""}`);

export const overflow = (page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);

/** Listens for errors in the page; expected refusals (401, 403, 409) are not problems. */
export function watch(page) {
  page.on("console", (message) => {
    if (message.type() === "error" && !/status of 40[139]/.test(message.text())) problems.push(message.text());
  });
  page.on("pageerror", (error) => problems.push(`PAGEERROR ${error.message}`));
}

/** Calls the API as the person signed in on the page, with a fresh operation key. */
export async function api(page, method, path, body) {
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

/** Runs a journey and prints what passed; the process fails if any check or console problem did. */
export async function journey(run) {
  const browser = await chromium.launch({ channel: "chrome", headless: true });
  try {
    await run(browser);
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
}
