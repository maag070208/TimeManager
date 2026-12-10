import { expect } from "@playwright/test";
import { createBdd } from "playwright-bdd";
import { unique } from "../e2e/platform-kit";
import { test } from "./fixtures";

const { When, Then } = createBdd(test);

When("agrego el departamento {string}", async ({ page, escenario }, nombre: string) => {
  escenario.departamento = `${nombre} ${unique("")}`.trim();
  await page.locator('input[name="setupDepartment"]').fill(escenario.departamento);
  await page.getByRole("button", { name: "Agregar" }).click();
});

Then("veo el departamento agregado", async ({ page, escenario }) => {
  await expect(page.getByRole("listitem").filter({ hasText: escenario.departamento! })).toBeVisible({ timeout: 20_000 });
});

When("escribo el puesto {string} con salario {string}", async ({ page, escenario }, nombre: string, salario: string) => {
  escenario.puesto = `${nombre} ${unique("")}`.trim();
  await page.locator('input[name="setupPosition"]').fill(escenario.puesto);
  await page.locator('input[name="setupSalary"]').fill(salario);
});

When("agrego el puesto {string} con salario {string}", async ({ page, escenario }, nombre: string, salario: string) => {
  escenario.puesto = `${nombre} ${unique("")}`.trim();
  await page.locator('input[name="setupPosition"]').fill(escenario.puesto);
  await page.locator('input[name="setupSalary"]').fill(salario);
  await page.getByRole("button", { name: "Agregar" }).click();
});

Then("veo el puesto agregado", async ({ page, escenario }) => {
  await expect(page.getByRole("listitem").filter({ hasText: escenario.puesto! })).toBeVisible({ timeout: 20_000 });
});

When("elijo la checada {string}", async ({ page }, opcion: string) => {
  const radio = page.getByRole("radio", { name: new RegExp(opcion) });
  await radio.click();
  await expect(radio).toHaveAttribute("aria-checked", "true", { timeout: 20_000 });
});

When("elijo que la semana empieza en {string}", async ({ page }, dia: string) => {
  const radio = page.getByRole("radiogroup", { name: "Inicio de semana" }).getByRole("radio", { name: dia, exact: true });
  await radio.click();
  await expect(radio).toHaveAttribute("aria-checked", "true", { timeout: 20_000 });
});
