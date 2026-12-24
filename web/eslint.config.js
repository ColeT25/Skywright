import js from "@eslint/js";
import { defineConfig } from "eslint/config";
import playwright from "eslint-plugin-playwright";
import globals from "globals";

export default defineConfig([
  {
    files: ["*.config.js", "tests/**/*.js"],
    extends: [js.configs.recommended],
    languageOptions: { globals: globals.nodeBuiltin },
  },
  {
    files: ["tests/**/*.spec.js", "tests/sun.js"],
    languageOptions: { globals: globals.browser },
  },
  {
    files: ["tests/**/*.spec.js"],
    plugins: { playwright },
    rules: {
      "playwright/missing-playwright-await": [
        "error",
        { includePageLocatorMethods: true },
      ],
      "playwright/no-wait-for-timeout": "error",
    },
  },
  {
    files: ["site/src/jsMain/resources/service-worker.js"],
    extends: [js.configs.recommended],
    languageOptions: {
      sourceType: "script",
      globals: globals.serviceworker,
    },
  },
]);
