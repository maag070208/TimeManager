import { expect, test, type Page } from "@playwright/test";
import { dialog, gotoRoute, loginAcme, waitForApi } from "./ops-helpers";

/**
 * Tiempo extra (OT-01, OT-M01, ACT-24/25) y carga de pre-nómina (PAY-01).
 *
 * El seed deja días de tiempo extra PENDIENTES/APROBADOS/RECHAZADOS de la
 * semana en curso y un ledger semanal DRAFT; las decisiones que se toman aquí
 * no afectan a otras suites (cada archivo corre con su propio seed).
 */

const overtimeQuery = (page: Page) =>
  page.waitForResponse(
    (response) =>
      response.request().method() === "POST" && new URL(response.url()).pathname.endsWith("/overtime/query")
  );

const weeklyOvertimeGet = (page: Page) =>
  page.waitForResponse(
    (response) =>
      response.request().method() === "GET" && /\/nom\/overtime\/weekly$/.test(new URL(response.url()).pathname)
  );

const weeklyConfirm = (page: Page) =>
  page.waitForResponse(
    (response) =>
      response.request().method() === "POST" &&
      /\/nom\/overtime\/weekly\/[^/]+\/confirm$/.test(new URL(response.url()).pathname)
  );

test.describe("tiempo extra (acme.admin)", () => {
  const review = async (page: Page) => {
    const row = page.getByRole("row").filter({ hasText: /\d+ días? por revisar/ }).first();
    await expect(row).toBeVisible({ timeout: 20_000 });
    await row.getByRole("button", { name: "Revisar" }).click();
    const person = dialog(page, "Horas extra de");
    await expect(person).toBeVisible();
    return person;
  };

  test("[OT-01][OT-M01][ACT-24] aprueba un día pendiente y rechaza otro con motivo", async ({ page }) => {
    await loginAcme(page, "admin");
    const query = overtimeQuery(page);
    await gotoRoute(page, "/schedules/overtime/approval");
    expect((await query).ok()).toBe(true);

    await expect(page.getByText("Consulta y aprobación de horas extra del personal.")).toBeVisible();
    for (const kpi of ["Por aprobar", "Aprobado", "Horas dobles", "Triples y excedente"]) {
      await expect(page.getByText(kpi, { exact: true }).first()).toBeVisible();
    }

    const person = await review(page);
    const approveResponse = waitForApi(page, "/overtime/approvals");
    await person.getByRole("button", { name: "Aprobar", exact: true }).first().click();
    expect((await approveResponse).ok()).toBe(true);
    await expect(page.getByText(/1 día\(s\) aprobado\(s\)/)).toBeVisible();

    await expect(person.getByRole("button", { name: "Rechazar", exact: true }).first()).toBeVisible({ timeout: 20_000 });
    await person.getByRole("button", { name: "Rechazar", exact: true }).first().click();
    const rejectDialog = dialog(page, "Rechazar tiempo extra");
    await expect(rejectDialog).toBeVisible();
    await expect(rejectDialog).toContainText("No se contabilizará");
    await rejectDialog.locator('textarea[name="overtimeRejectNote"]').fill("Motivo E2E");
    const rejectResponse = waitForApi(page, "/overtime/approvals");
    await rejectDialog.getByRole("button", { name: "Rechazar", exact: true }).click();
    expect((await rejectResponse).ok()).toBe(true);
    await expect(page.getByText(/1 día\(s\) rechazado\(s\)/)).toBeVisible();
    await expect(person.getByText("Rechazada").first()).toBeVisible({ timeout: 20_000 });
  });

  test("[OT-01] el RH entra en solo lectura (sin decidir ni confirmar)", async ({ page }) => {
    await loginAcme(page, "rh");
    const query = overtimeQuery(page);
    await gotoRoute(page, "/schedules/overtime/approval");
    expect((await query).ok()).toBe(true);

    await expect(page.getByText("Aprobado", { exact: true }).first()).toBeVisible();
    await expect(page.getByText("Por aprobar", { exact: true })).toHaveCount(0);
    await expect(page.getByRole("button", { name: "Aprobar", exact: true })).toHaveCount(0);
    await expect(page.getByRole("button", { name: "Rechazar", exact: true })).toHaveCount(0);
    await expect(page.getByRole("button", { name: "Confirmar semana", exact: true })).toHaveCount(0);
  });

  test("[OT-01][ACT-25] confirma la semana LFT cuando ya no hay días por revisar y la congela", async ({ page }) => {
    await loginAcme(page, "admin");
    const ledger = weeklyOvertimeGet(page);
    await gotoRoute(page, "/schedules/overtime/approval");
    expect((await ledger).ok()).toBe(true);

    const person = await review(page);
    const confirm = person.getByRole("button", { name: "Confirmar semana", exact: true });
    await expect(confirm).toBeDisabled();

    const approveAll = waitForApi(page, "/overtime/approvals");
    await person.getByRole("button", { name: "Aprobar pendientes" }).click();
    expect((await approveAll).ok()).toBe(true);
    await expect(confirm).toBeEnabled({ timeout: 20_000 });

    const confirmResponse = weeklyConfirm(page);
    await confirm.click();
    expect((await confirmResponse).ok()).toBe(true);
    await expect(page.getByText("Semana confirmada y congelada.")).toBeVisible();
    await expect(person.getByText("Semana confirmada: sus días ya no cambian.")).toBeVisible();
  });
});

test.describe("pre-nómina (PAY-01)", () => {
  test("[PAY-01] carga el reporte semanal y navega otra semana", async ({ page }) => {
    await loginAcme(page, "admin");
    const report = waitForApi(page, "/schedules/weekly-attendance");
    await gotoRoute(page, "/schedules/payroll");
    expect((await report).ok()).toBe(true);

    await expect(page.getByText("Reporte semanal", { exact: true })).toBeVisible();
    for (const kpi of ["Personas", "Horas trabajadas", "HE calculadas", "HE aprobadas", "Faltas"]) {
      await expect(page.getByText(kpi, { exact: true }).first()).toBeVisible();
    }
    // Acciones rápidas de la pre-nómina.
    await expect(page.getByRole("button", { name: /Verificar por departamento/ })).toBeVisible();
    await expect(page.getByRole("button", { name: /Cerrar pre-nómina/ })).toBeVisible();
    await expect(page.getByRole("button", { name: /Historial/ })).toBeVisible();
    await expect(page.getByRole("table").first()).toBeVisible();

    // Cambiar de semana vuelve a consultar el reporte.
    const previousWeek = waitForApi(page, "/schedules/weekly-attendance");
    await page.getByRole("button", { name: "Semana anterior" }).click();
    expect((await previousWeek).ok()).toBe(true);
    await expect(page.getByText("Reporte semanal", { exact: true })).toBeVisible();
    await expect(page.getByText("No se pudo generar el reporte")).toHaveCount(0);
  });
});
