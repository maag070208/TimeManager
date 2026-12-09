import { expect } from "@playwright/test";
import { createBdd } from "playwright-bdd";
import { PLATFORM, loginForm } from "../e2e/helpers";
import { createTenantViaUi, loginPlatform } from "../e2e/platform-kit";
import { test } from "./fixtures";

const { Given, When, Then } = createBdd(test);

Given("que la plataforma dio de alta un cliente nuevo", async ({ browser, escenario }) => {
  const platform = await browser.newPage();
  await loginPlatform(platform);
  escenario.cliente = await createTenantViaUi(platform);
  await platform.close();
});

async function abrirAccesoDelCliente(page: import("@playwright/test").Page, slug: string) {
  // Si ya hay una sesión (p. ej. la de plataforma), se borra con la app cerrada
  // para que no la vuelva a guardar.
  await page.goto("about:blank");
  const cdp = await page.context().newCDPSession(page);
  await cdp.send("Storage.clearDataForOrigin", { origin: PLATFORM.base, storageTypes: "local_storage,session_storage" });
  await cdp.detach();
  await page.goto(`${PLATFORM.base}/#/${slug}/login`);
}

When("su administrador abre el acceso de su empresa", async ({ page, escenario }) => {
  await abrirAccesoDelCliente(page, escenario.cliente!.slug);
});

Then("no aparece el formulario de acceso", async ({ page }) => {
  await expect(loginForm(page)).toHaveCount(0);
});

When("su administrador entra con la contraseña provisional", async ({ page, escenario }) => {
  const cliente = escenario.cliente!;
  await abrirAccesoDelCliente(page, cliente.slug);
  const form = loginForm(page);
  await form.waitFor({ state: "visible", timeout: 30_000 });
  await page.locator('input[name="username"]').fill(cliente.admin);
  await page.locator('input[name="password"]').fill(cliente.password);
  await form.locator('button[type="submit"]').click();
});

When("escribo la contraseña nueva {string} dos veces", async ({ page }, password: string) => {
  await page.locator('input[name="newPassword"]').fill(password);
  await page.locator('input[name="confirm"]').fill(password);
});

Then("no se pide la contraseña actual", async ({ page }) => {
  await expect(page.locator('input[name="newPassword"]')).toBeVisible({ timeout: 30_000 });
  await expect(page.locator('input[name="currentPassword"]')).toHaveCount(0);
});

Then("se pide la contraseña actual", async ({ page }) => {
  await expect(page.locator('input[name="currentPassword"]')).toBeVisible({ timeout: 30_000 });
});
