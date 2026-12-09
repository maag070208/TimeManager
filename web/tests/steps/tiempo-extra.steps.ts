import { expect, type Page } from "@playwright/test";
import { createBdd } from "playwright-bdd";
import { dialog } from "../e2e/ops-helpers";
import { test } from "./fixtures";

const { When, Then } = createBdd(test);

const decision = (page: Page) =>
  page.waitForResponse(
    (response) => response.request().method() === "POST" && new URL(response.url()).pathname.endsWith("/overtime/approvals")
  );

const revision = (page: Page) => dialog(page, "Horas extra de");
const pendientes = (page: Page) => page.getByText(/\d+ días? por revisar/);

When("abro tiempo extra", async ({ page }) => {
  const origin = new URL(page.url()).origin;
  await page.goto(`${origin}/#/schedules/overtime/approval`);
  await expect(page.getByText("Consulta y aprobación de horas extra del personal.")).toBeVisible({ timeout: 30_000 });
});

Then("veo los indicadores de la semana", async ({ page }) => {
  for (const kpi of ["Por aprobar", "Aprobado", "Horas dobles", "Triples y excedente"]) {
    await expect(page.getByText(kpi, { exact: true }).first()).toBeVisible({ timeout: 30_000 });
  }
});

Then("veo a una persona con días por revisar", async ({ page }) => {
  await expect(pendientes(page).first()).toBeVisible({ timeout: 30_000 });
});

When("reviso a la persona con días por revisar", async ({ page }) => {
  const fila = page.getByRole("row").filter({ has: pendientes(page) }).first();
  await expect(fila).toBeVisible({ timeout: 30_000 });
  await fila.getByRole("button", { name: "Revisar" }).click();
  await expect(revision(page)).toBeVisible();
});

When("rechazo su primer día pendiente con el motivo {string}", async ({ page }, motivo: string) => {
  await revision(page).getByRole("button", { name: "Rechazar", exact: true }).first().click();
  const rechazo = dialog(page, "Rechazar tiempo extra");
  await rechazo.locator('textarea[name="overtimeRejectNote"]').fill(motivo);
  const guardado = decision(page);
  await rechazo.getByRole("button", { name: "Rechazar", exact: true }).click();
  expect((await guardado).ok()).toBe(true);
  await expect(revision(page).getByText("Rechazada").first()).toBeVisible({ timeout: 30_000 });
});

When("apruebo sus días pendientes", async ({ page }) => {
  const dialogo = revision(page);
  const boton = dialogo.getByRole("button", { name: "Aprobar pendientes" });
  if (await boton.count()) {
    const guardado = decision(page);
    await boton.click();
    expect((await guardado).ok()).toBe(true);
  }
  await expect(dialogo.getByRole("button", { name: "Aprobar", exact: true })).toHaveCount(0, { timeout: 30_000 });
});

When("confirmo su semana", async ({ page }) => {
  const confirmada = page.waitForResponse(
    (response) => response.request().method() === "POST" && /\/nom\/overtime\/weekly\/[^/]+\/confirm$/.test(new URL(response.url()).pathname)
  );
  await revision(page).getByRole("button", { name: "Confirmar semana" }).click();
  expect((await confirmada).ok()).toBe(true);
});

Then("ya no hay botones para aprobar", async ({ page }) => {
  await expect(page.getByRole("button", { name: "Aprobar", exact: true })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Aprobar pendientes" })).toHaveCount(0);
});

Then("no veo el indicador {string}", async ({ page }, kpi: string) => {
  await expect(page.getByText("Aprobado", { exact: true }).first()).toBeVisible({ timeout: 30_000 });
  await expect(page.getByText(kpi, { exact: true })).toHaveCount(0);
});
