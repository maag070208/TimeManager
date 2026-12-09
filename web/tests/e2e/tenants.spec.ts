import { expect, test, type Page } from "@playwright/test";
import { PLATFORM } from "./helpers";
import { loginReady } from "./session";

/**
 * Consola de plataforma (E2E-3): catálogo de planes. La lista de clientes, el
 * alta, suspender/reactivar y entrar como soporte viven en Gherkin:
 * tests/features/consola-clientes.feature.
 */
test.use({ timezoneId: "America/Mexico_City" });

const BASE = PLATFORM.base;

async function enter(page: Page): Promise<void> {
  await loginReady(page, BASE, PLATFORM.admin, /Tus clientes, su estado y su uso\./);
}

const rowOf = (page: Page, name: string) => page.locator("tr", { hasText: name }).first();
const dialog = (page: Page) => page.locator('[data-it-dialog="true"]');

test.describe("consola de planes", () => {
  test("la consola de planes carga y da de alta un plan", async ({ page }) => {
    await enter(page);
    await page.goto(`${BASE}/#/plans`);
    await expect(page.getByText("Catálogo de planes")).toBeVisible({ timeout: 20_000 });
    await expect(page.getByText("Relojes")).toBeVisible();
    await page.getByRole("button", { name: /Nuevo plan/ }).click();

    const create = dialog(page);
    await expect(create.getByText("Nuevo plan").first()).toBeVisible();
    await create.locator('input[name="name"]').fill("Plan E2E");
    await create.locator('input[name="employeeLimit"]').fill("20");
    await create.locator('input[name="clockLimit"]').fill("2");
    await create.locator('input[name="monthlyPrice"]').fill("199");
    await create.getByRole("button", { name: "Guardar plan" }).click();

    await expect(rowOf(page, "Plan E2E")).toBeVisible({ timeout: 20_000 });
    await expect(rowOf(page, "Plan E2E").getByText("20")).toBeVisible();
  });
});
