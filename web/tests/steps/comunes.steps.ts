import { expect } from "@playwright/test";
import { createBdd } from "playwright-bdd";
import { E2E_PASSWORD, PLATFORM, loginForm } from "../e2e/helpers";

import { test } from "./fixtures";

const { Given, When, Then } = createBdd(test);

const clientBase = (slug: string) => `http://${slug}.localhost:5106`;

async function submitLogin(page: import("@playwright/test").Page, username: string, password: string) {
  const form = loginForm(page);
  await form.waitFor({ state: "visible", timeout: 20_000 });
  await page.locator('input[name="username"]').fill(username);
  await page.locator('input[name="password"]').fill(password);
  await form.locator('button[type="submit"]').click({ force: true });
}

Given("que abro el acceso del cliente {string}", async ({ page }, slug: string) => {
  await page.goto(`${clientBase(slug)}/`);
});

Given("que abro el acceso de plataforma", async ({ page }) => {
  await page.goto(`${PLATFORM.base}/#/login?admin=1`);
});

Given("que abro la ruta {string}", async ({ page }, path: string) => {
  await page.goto(`${PLATFORM.base}${path}`);
});

Given("que inicié sesión en {string} como {string}", async ({ page }, slug: string, username: string) => {
  await page.goto(`${clientBase(slug)}/`);
  await submitLogin(page, username, E2E_PASSWORD);
  await expect(loginForm(page)).toHaveCount(0, { timeout: 20_000 });
});

When("inicio sesión como {string}", async ({ page }, username: string) => {
  await submitLogin(page, username, E2E_PASSWORD);
});

When("inicio sesión como {string} con la contraseña {string}", async ({ page }, username: string, password: string) => {
  await submitLogin(page, username, password);
});

When("recargo la página", async ({ page }) => {
  await page.reload();
});

When("pulso el botón {string}", async ({ page }, name: string) => {
  await page.getByRole("button", { name }).click();
});

When("voy a {string}", async ({ page }, hashPath: string) => {
  const url = new URL(page.url());
  await page.goto(`${url.origin}/${hashPath}`);
});

Then("estoy dentro de la app", async ({ page }) => {
  await expect(loginForm(page)).toHaveCount(0, { timeout: 20_000 });
});

Then("sigo en el formulario de acceso", async ({ page }) => {
  await expect(loginForm(page)).toBeVisible({ timeout: 20_000 });
});

Then("ya no veo el texto {string}", async ({ page }, text: string) => {
  await expect(page.getByText(text)).toHaveCount(0, { timeout: 40_000 });
});

Then("veo el texto {string}", async ({ page }, text: string) => {
  await expect(page.getByText(text).first()).toBeVisible({ timeout: 30_000 });
});

Then("tomo una captura {string}", async ({ page, $testInfo }, nombre: string) => {
  const body = await page.screenshot({ fullPage: true, animations: "disabled" });
  await $testInfo.attach(nombre, { body, contentType: "image/png" });
});
