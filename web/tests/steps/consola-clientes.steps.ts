import { expect, type Page } from "@playwright/test";
import { createBdd } from "playwright-bdd";
import {
  createTenantViaUi,
  dialog,
  gotoPlatform,
  loginPlatform,
  pickSelect,
  rowOf,
  unique,
} from "../e2e/platform-kit";
import { test } from "./fixtures";

const { Given, When, Then } = createBdd(test);

const tenantRows = (page: Page) => page.locator("tbody tr");
const searchBox = (page: Page) => page.locator('input[name="tenantSearch"]');
const toggle = (page: Page, name: string) => page.getByRole("switch", { name, exact: true });

async function openList(page: Page) {
  await gotoPlatform(page, "/tenants");
  await expect(page.getByRole("heading", { level: 1, name: "Clientes" })).toBeVisible({ timeout: 30_000 });
  await expect(tenantRows(page).first()).toBeVisible({ timeout: 30_000 });
}

async function openCreateForm(page: Page) {
  await openList(page);
  await page.getByRole("button", { name: /Nuevo cliente/ }).click();
  await expect(page.getByRole("heading", { level: 1, name: "Nuevo cliente" })).toBeVisible({ timeout: 30_000 });
}

Given("que entré a la consola de plataforma", async ({ page }) => {
  await loginPlatform(page);
});

const darDeAlta = async ({ page, escenario }: { page: Page; escenario: { cliente?: Awaited<ReturnType<typeof createTenantViaUi>> } }) => {
  escenario.cliente = await createTenantViaUi(page);
};
Given("que doy de alta un cliente nuevo", darDeAlta);
When("doy de alta un cliente nuevo", darDeAlta);

When("abro la lista de clientes", async ({ page }) => {
  await openList(page);
});

When("busco el cliente {string}", async ({ page }, text: string) => {
  await searchBox(page).fill(text);
});

Then("veo al cliente {string} en la lista", async ({ page }, name: string) => {
  await expect(rowOf(page, name)).toBeVisible();
});

Then("no veo al cliente {string} en la lista", async ({ page }, name: string) => {
  await expect(page.locator("tbody tr", { hasText: name })).toHaveCount(0);
});

Then("el primer cliente de la lista es el que acabo de dar de alta", async ({ page, escenario }) => {
  await expect(tenantRows(page).first()).toContainText(escenario.cliente!.name);
});

Then("los clientes están ordenados del más nuevo al más viejo", async ({ page }) => {
  const meses = ["ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic"];
  const altas = await tenantRows(page).evaluateAll((rows) =>
    rows.map((row) => row.querySelector("td:last-child span")?.textContent?.trim() ?? "")
  );
  const fechas = altas.map((texto) => {
    const [dia, mes, anio] = texto.split(" ");
    return Number(anio) * 10_000 + (meses.indexOf(mes.toLowerCase().slice(0, 3)) + 1) * 100 + Number(dia);
  });
  expect(fechas.every((fecha) => !Number.isNaN(fecha))).toBe(true);
  expect(fechas).toEqual([...fechas].sort((a, b) => b - a));
});

When("abro el formulario de nuevo cliente", async ({ page }) => {
  await openCreateForm(page);
});

When("escribo el nombre de empresa {string}", async ({ page }, name: string) => {
  await page.locator('input[name="name"]').fill(name);
});

Then("el subdominio propuesto es {string}", async ({ page }, slug: string) => {
  await expect(page.locator('input[name="slug"]')).toHaveValue(slug);
});

When("lleno el alta con el subdominio {string}", async ({ page }, slug: string) => {
  const admin = `qa.${unique("")}`.replace(/[^a-z0-9.]/g, "");
  await page.locator('input[name="name"]').fill(`Cliente QA ${unique("")}`);
  await page.locator('input[name="slug"]').fill(slug);
  await page.locator('input[name="adminName"]').fill("Admin Duplicado");
  await page.locator('input[name="adminEmail"]').fill(`${admin.replace(/\./g, "")}@timemanager.test`);
  await page.locator('input[name="adminUsername"]').fill(admin);
});

Then("sigo en el formulario de nuevo cliente", async ({ page }) => {
  await page.waitForTimeout(1_500);
  await expect(page.getByRole("heading", { level: 1, name: "Nuevo cliente" })).toBeVisible();
  await expect(page.getByText("está listo")).toHaveCount(0);
});

Then("veo el usuario del administrador del cliente", async ({ page, escenario }) => {
  await expect(page.getByText(escenario.cliente!.admin, { exact: true }).first()).toBeVisible();
});

Given("abro la ficha del cliente", async ({ page, escenario }) => {
  const { name } = escenario.cliente!;
  await openList(page);
  await rowOf(page, name).getByText(name, { exact: true }).click();
  await expect(page.getByRole("heading", { level: 1, name })).toBeVisible({ timeout: 30_000 });
});

When("confirmo con {string}", async ({ page }, button: string) => {
  await dialog(page).getByRole("button", { name: button, exact: true }).click();
});

Given("suspendo al cliente", async ({ page }) => {
  await page.getByRole("button", { name: "Suspender" }).click();
  await dialog(page).getByRole("button", { name: "Suspender", exact: true }).click();
  await expect(page.getByRole("button", { name: "Reactivar" })).toBeVisible({ timeout: 20_000 });
});

Then("la ficha dice que el cliente está {string}", async ({ page }, estado: string) => {
  await expect(page.getByText(new RegExp(`localhost[^·]*· ${estado}`)).first()).toBeVisible({ timeout: 20_000 });
});

Then("el botón {string} está deshabilitado", async ({ page }, name: string) => {
  await expect(page.getByRole("button", { name })).toBeDisabled();
});

Then("el botón {string} está habilitado", async ({ page }, name: string) => {
  await expect(page.getByRole("button", { name })).toBeEnabled();
});

Then("veo el nombre del cliente en la barra superior", async ({ page, escenario }) => {
  await expect(page.getByText(escenario.cliente!.name).first()).toBeVisible({ timeout: 30_000 });
  await expect(page).not.toHaveURL(/#\/tenants/);
});

When("abro la pestaña de módulos", async ({ page }) => {
  await page.getByRole("button", { name: /^Módulos \d+\/\d+$/ }).click();
  await expect(page.getByText("Módulos y pantallas")).toBeVisible({ timeout: 30_000 });
});

When("pulso la pestaña {string}", async ({ page }, name: string) => {
  await page.getByRole("button", { name, exact: true }).click();
});

When("apago el interruptor {string}", async ({ page }, name: string) => {
  await toggle(page, name).click();
});

When("enciendo el interruptor {string}", async ({ page }, name: string) => {
  await expect(toggle(page, name)).toHaveAttribute("aria-checked", "false");
  await toggle(page, name).click();
});

Then("el interruptor {string} está apagado", async ({ page }, name: string) => {
  await expect(toggle(page, name)).toHaveAttribute("aria-checked", "false", { timeout: 20_000 });
});

Then("el interruptor {string} está encendido", async ({ page }, name: string) => {
  await expect(toggle(page, name)).toHaveAttribute("aria-checked", "true", { timeout: 20_000 });
});

When("asigno el plan {string}", async ({ page }, plan: string) => {
  await page.getByRole("button", { name: "Asignar", exact: true }).click();
  const value = await page
    .locator('select[name="planId"] option')
    .evaluateAll((options, label) => {
      const match = options.find((option) => (option.textContent ?? "").startsWith(label));
      return match ? (match as HTMLOptionElement).value : "";
    }, plan);
  expect(value, `No existe el plan ${plan}`).not.toBe("");
  await pickSelect(page, "planId", value);
  await dialog(page).getByRole("button", { name: "Guardar plan" }).click();
  await expect(page.locator('select[name="planId"]')).toHaveCount(0, { timeout: 20_000 });
});

Then("la cuenta muestra el plan {string}", async ({ page }, plan: string) => {
  await expect(page.getByText(plan, { exact: true }).first()).toBeVisible({ timeout: 20_000 });
});

async function openChargeDialog(page: Page) {
  await page.getByRole("button", { name: "Facturación", exact: true }).click();
  await expect(page.getByText("Kardex de pagos")).toBeVisible();
  await page.getByRole("button", { name: /Registrar cargo/ }).first().click();
  await expect(page.locator('input[name="payAmount"]')).toBeVisible();
}

When("registro un cargo de {int} pesos", async ({ page, escenario }, amount: number) => {
  escenario.concepto = `Cargo QA ${unique("")}`;
  await openChargeDialog(page);
  await page.locator('input[name="payConcept"]').fill(escenario.concepto);
  await page.locator('input[name="payPeriod"]').fill(new Date().toISOString().slice(0, 7));
  await page.locator('input[name="payAmount"]').fill(String(amount));
  await page.getByRole("button", { name: "Registrar", exact: true }).click();
  await expect(page.locator('input[name="payAmount"]')).toHaveCount(0, { timeout: 20_000 });
});

When("intento registrar un cargo sin monto", async ({ page }) => {
  await openChargeDialog(page);
  await page.locator('input[name="payAmount"]').fill("");
  await page.getByRole("button", { name: "Registrar", exact: true }).click();
});

Then("el diálogo de cargo sigue abierto", async ({ page }) => {
  await page.waitForTimeout(1_000);
  await expect(page.locator('input[name="payAmount"]')).toBeVisible();
});

Then("el cargo aparece en el kardex como {string}", async ({ page, escenario }, estado: string) => {
  const row = page.locator("div, tr", { hasText: escenario.concepto! }).filter({ hasText: estado }).last();
  await expect(row).toBeVisible({ timeout: 20_000 });
});

When("marco el cargo como pagado", async ({ page }) => {
  await page.getByRole("button", { name: "Registrar pago" }).first().click();
});

When("cambio el nombre del cliente a {string}", async ({ page, escenario }, name: string) => {
  escenario.cliente = { ...escenario.cliente!, name };
  await page.getByRole("button", { name: "Editar" }).click();
  await page.locator('input[name="tenantName"]').fill(name);
  await dialog(page).getByRole("button", { name: "Guardar", exact: true }).click();
});

Then("el título de la ficha es {string}", async ({ page }, name: string) => {
  await expect(page.getByRole("heading", { level: 1, name })).toBeVisible({ timeout: 20_000 });
});

const CANALES = ["Web", "App móvil", "Reloj checador"];

Given("el canal {string} está encendido", async ({ page }, name: string) => {
  if ((await toggle(page, name).getAttribute("aria-checked")) !== "true") {
    await toggle(page, name).click();
    await expect(toggle(page, name)).toHaveAttribute("aria-checked", "true", { timeout: 20_000 });
  }
});

When("dejo solo el canal {string} encendido", async ({ page }, keep: string) => {
  if ((await toggle(page, keep).getAttribute("aria-checked")) !== "true") {
    await toggle(page, keep).click();
    await expect(toggle(page, keep)).toHaveAttribute("aria-checked", "true", { timeout: 20_000 });
  }
  for (const name of CANALES.filter((canal) => canal !== keep)) {
    if ((await toggle(page, name).getAttribute("aria-checked")) === "true") {
      await toggle(page, name).click();
      await expect(toggle(page, name)).toHaveAttribute("aria-checked", "false", { timeout: 20_000 });
    }
  }
});

Then("el interruptor {string} no se deja apagar", async ({ page }, name: string) => {
  await toggle(page, name).click({ force: true });
  await page.waitForTimeout(1_000);
  await expect(toggle(page, name)).toHaveAttribute("aria-checked", "true");
});
