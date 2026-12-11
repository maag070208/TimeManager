import { test } from "node:test";
import assert from "node:assert/strict";
import type { PrismaClient } from "@prisma/client";
import { PayrollSettingsService } from "./payroll-settings.service";

const emptyDb = { payrollSettings: { findUnique: async () => null } } as unknown as PrismaClient;
const period = { periodStart: "2026-12-07", periodEnd: "2026-12-12", daysWorked: 6 };

test("sin salario guardado el cálculo de prueba responde 400 con su código, no un error del servidor", async () => {
  await assert.rejects(
    new PayrollSettingsService(emptyDb).calculate("t1", period),
    (error: { status?: number; statusCode?: number; code?: string; message?: string }) =>
      (error.status ?? error.statusCode) === 400 && (error.code ?? error.message) === "PAYROLL_SALARY_REQUIRED"
  );
});

test("el cálculo de prueba usa lo que está en pantalla sin guardarlo", async () => {
  const result = await new PayrollSettingsService(emptyDb).calculate("t1", { ...period, draft: { defaultDailySalary: 240 } });
  assert.equal(result.dailySalary, 240);
  assert.equal(result.perceptions > 0, true);
});
