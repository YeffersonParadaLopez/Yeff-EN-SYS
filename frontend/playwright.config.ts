import { randomBytes } from "node:crypto";
import { defineConfig } from "@playwright/test";

const baseURL = "http://127.0.0.1:18083";
const database = "jdbc:h2:mem:yeff_e2e;MODE=Oracle;DB_CLOSE_DELAY=-1";

// El proceso de Playwright y sus trabajadores comparten esta clave efímera.
// El profesor de pruebas es independiente de la cuenta de desarrollo.
process.env.YEFF_E2E_ADMIN ??= randomBytes(24).toString("base64url");

export default defineConfig({
  testDir: "./e2e",
  workers: 1,
  timeout: 60_000,
  use: {
    baseURL,
    locale: "es-HN",
    viewport: { width: 1366, height: 768 },
    browserName: "chromium",
    launchOptions: { executablePath: process.env.CHROMIUM_PATH },
  },
  webServer: {
    command: "java -jar ../backend/target/yeff.jar",
    env: {
      SERVER_ADDRESS: "127.0.0.1",
      SERVER_PORT: "18083",
      SPRING_PROFILES_ACTIVE: "e2e",
      SPRING_DATASOURCE_URL: database,
      SPRING_DATASOURCE_USERNAME: "sa",
      SPRING_DATASOURCE_PASSWORD: "",
      SPRING_FLYWAY_URL: database,
      SPRING_FLYWAY_USER: "sa",
      SPRING_FLYWAY_PASSWORD: "",
      YEFF_ADMIN_PASSWORD: process.env.YEFF_E2E_ADMIN,
    },
    url: baseURL,
    reuseExistingServer: false,
    timeout: 90_000,
  },
});
