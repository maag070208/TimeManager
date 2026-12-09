import { expect, type Page } from "@playwright/test";
import { createBdd } from "playwright-bdd";
import { unique } from "../e2e/platform-kit";
import { adminSession, createStaffAccount } from "../e2e/rh-fixtures";
import { test } from "./fixtures";

const { Given, When, Then } = createBdd(test);

const filaDelPuesto = (page: Page, puesto: string) => page.locator("tr", { hasText: puesto });

Given("abro el catálogo de puestos", async ({ page }) => {
  const origin = new URL(page.url()).origin;
  await page.goto(`${origin}/#/settings/catalogs?tab=positions`);
  await expect(page.getByText("Puestos", { exact: true }).first()).toBeVisible({ timeout: 30_000 });
});

Then("ya no se pide un puesto de trabajo aparte", async ({ page }) => {
  await expect(page.locator('input[name="catalogName"]')).toBeVisible();
  await expect(page.getByText("Puesto de trabajo", { exact: true })).toHaveCount(0);
});

When("escribo el nombre {string}", async ({ page, escenario }, nombre: string) => {
  escenario.puesto = `${nombre} ${unique("")}`.trim();
  await page.locator('input[name="catalogName"]').fill(escenario.puesto);
});

When("escribo el salario diario {string}", async ({ page }, salario: string) => {
  await page.locator('input[name="catalogSalary"]').fill(salario);
});

Then("veo el puesto con el salario {string}", async ({ page, escenario }, salario: string) => {
  await expect(page.locator('input[name="catalogName"]')).toHaveCount(0, { timeout: 20_000 });
  const fila = filaDelPuesto(page, escenario.puesto!);
  await expect(fila).toBeVisible({ timeout: 20_000 });
  await expect(fila).toContainText(salario);
});

Then("el puesto tiene {int} persona", async ({ page, escenario }, personas: number) => {
  await expect(filaDelPuesto(page, escenario.puesto!)).toContainText(String(personas));
});

Given("una persona del cliente", async ({ request, escenario }) => {
  const session = await adminSession(request);
  const persona = await createStaffAccount(request, session);
  escenario.personaId = persona.id;
});

When("abro la edición de su expediente", async ({ page, escenario }) => {
  const origin = new URL(page.url()).origin;
  await page.goto(`${origin}/#/employees/${escenario.personaId}/edit`);
  await expect(page.getByRole("heading", { level: 1, name: "Editar Información" })).toBeVisible({ timeout: 30_000 });
});

When("le escribo el puesto nuevo {string}", async ({ page, escenario }, nombre: string) => {
  escenario.puesto = `${nombre} ${unique("")}`.trim();
  const campo = page.getByPlaceholder("Elige o escribe un puesto");
  await campo.click();
  await campo.fill(escenario.puesto);
  await page.getByText(`Nuevo puesto «${escenario.puesto}»`, { exact: true }).last().click();
});

When("guardo su expediente", async ({ page }) => {
  const guardado = page.waitForResponse(
    (response) => response.request().method() === "PATCH" && new URL(response.url()).pathname.endsWith("/profile")
  );
  await page.getByRole("button", { name: "Guardar cambios" }).click();
  expect((await guardado).ok()).toBe(true);
});
