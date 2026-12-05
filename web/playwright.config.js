import { defineConfig } from "@playwright/test";

export default defineConfig({
  testDir: "./tests",
  forbidOnly: Boolean(process.env.CI),
  outputDir: "./build/playwright/results",
  use: {
    baseURL: "http://127.0.0.1:4173",
    trace: "retain-on-failure",
  },
  webServer: {
    command: "node tests/serve.js 4173",
    url: "http://127.0.0.1:4173",
    reuseExistingServer: false,
  },
});
