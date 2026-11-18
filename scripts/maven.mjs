import { spawnSync } from "node:child_process";
import { existsSync, readdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const REQUIRED_JAVA = "25";
const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const service = join(root, "services", "platform");

/** Finds a JDK 25 so the build does not depend on a global JAVA_HOME pointing elsewhere. */
function findJavaHome() {
  const current = process.env.JAVA_HOME;
  if (current?.includes(`jdk-${REQUIRED_JAVA}`)) return current;
  const folders = ["C:\\Program Files\\Java", "C:\\Program Files\\Eclipse Adoptium", "C:\\Program Files\\Amazon Corretto"];
  for (const folder of folders) {
    if (!existsSync(folder)) continue;
    const match = readdirSync(folder).find((name) => new RegExp(`^jdk-?${REQUIRED_JAVA}`).test(name));
    if (match) return join(folder, match);
  }
  return current;
}

const isWindows = process.platform === "win32";
const result = spawnSync(isWindows ? ".\\mvnw.cmd" : "./mvnw", process.argv.slice(2), {
  cwd: service,
  stdio: "inherit",
  shell: isWindows,
  env: { ...process.env, JAVA_HOME: findJavaHome() },
});

process.exit(result.status ?? 1);
