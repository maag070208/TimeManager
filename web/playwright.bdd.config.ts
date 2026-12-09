import { defineConfig, devices } from "@playwright/test";
import { defineBddConfig } from "playwright-bdd";
import base from "./playwright.config";

const testDir = defineBddConfig({
  features: "tests/features/**/*.feature",
  steps: "tests/steps/**/*.ts",
  language: "es",
  outputDir: ".features-gen",
});

export default defineConfig({
  ...base,
  testDir,
  reporter: [["list"], ["html", { open: "never", outputFolder: "playwright-report-bdd" }]],
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
});
