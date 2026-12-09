import { expect, type Page } from "@playwright/test";
import { createBdd } from "playwright-bdd";
import { unique } from "../e2e/platform-kit";
import { test } from "./fixtures";

const { Given, When, Then } = createBdd(test);

const cargoInput = (page: Page) => page.getByPlaceholder("Escribe o elige un cargo (opcional)");
const opcion = (page: Page, text: string) => page.getByText(text, { exact: true }).last();

async function nombrar(page: Page, escenario: { puesto?: string }, nombre: string) {
  escenario.puesto = `${nombre} ${unique("")}`.trim();
  await page.locator('input[name="catalogName"]').fill(escenario.puesto);
}

async function escribirCargo(page: Page, cargo: string) {
  await cargoInput(page).click();
  await cargoInput(page).fill(cargo);
}

async function guardar(page: Page) {
  await page.getByRole("button", { name: "Guardar", exact: true }).click();
  await expect(page.locator('input[name="catalogName"]')).toHaveCount(0, { timeout: 20_000 });
}

Given("abro el catálogo de puestos de nómina", async ({ page }) => {
  const origin = new URL(page.url()).origin;
  await page.goto(`${origin}/#/settings/catalogs?tab=positions`);
  await expect(page.getByText("Puestos de nómina").first()).toBeVisible({ timeout: 30_000 });
});

When("escribo el nombre {string}", async ({ page, escenario }, nombre: string) => {
  await nombrar(page, escenario, nombre);
});

When("escribo el cargo {string}", async ({ page }, cargo: string) => {
  await escribirCargo(page, cargo);
});

When("escribo el salario diario {string}", async ({ page }, salario: string) => {
  await page.locator('input[name="catalogSalary"]').fill(salario);
});

Then("se ofrece usar el cargo {string}", async ({ page }, cargo: string) => {
  await expect(opcion(page, `Usar «${cargo}»`)).toBeVisible();
});

When("elijo usar el cargo {string}", async ({ page }, cargo: string) => {
  await opcion(page, `Usar «${cargo}»`).click();
});

Then("se sugiere el cargo {string}", async ({ page }, cargo: string) => {
  await expect(opcion(page, cargo)).toBeVisible();
});

Given("que agregué un puesto con el cargo {string}", async ({ page, escenario }, cargo: string) => {
  await page.getByRole("button", { name: "Agregar" }).click();
  await nombrar(page, escenario, "Puesto previo");
  await escribirCargo(page, cargo);
  await opcion(page, `Usar «${cargo}»`).click();
  await page.locator('input[name="catalogSalary"]').fill("320");
  await guardar(page);
});

Then("veo el puesto con el cargo {string}", async ({ page, escenario }, cargo: string) => {
  await expect(page.locator('input[name="catalogName"]')).toHaveCount(0, { timeout: 20_000 });
  const fila = page.locator("tr", { hasText: escenario.puesto! });
  await expect(fila).toBeVisible({ timeout: 20_000 });
  await expect(fila).toContainText(cargo);
});

Then("veo el puesto en el catálogo", async ({ page, escenario }) => {
  await expect(page.locator('input[name="catalogName"]')).toHaveCount(0, { timeout: 20_000 });
  await expect(page.locator("tr", { hasText: escenario.puesto! })).toBeVisible({ timeout: 20_000 });
});
