/**
 * Tiempo extra en una sola pantalla: la semana (dobles/triples) solo cuenta lo
 * aprobado día por día, no se confirma con días por aprobar y, ya confirmada,
 * sus días no se vuelven a decidir.
 */
import { after, before, test } from "node:test";
import assert from "node:assert/strict";
import {
  api,
  clientSession,
  createPunch,
  createTenant,
  createUser,
  expectError,
  expectStatus,
  setupSuite,
  stopSuite,
  unique,
  type Session,
  type TenantFixture,
} from "./harness";

const DAY = "2026-11-05"; // jueves
/** 09:00 y 20:00 CDMX: 3 h después de la salida de las 17:00. */
const ENTRY = new Date("2026-11-05T15:00:00.000Z");
const EXIT = new Date("2026-11-06T02:00:00.000Z");

interface Ledger {
  id: string;
  userId: string;
  otDoubleMin: number;
  status: string;
}

let tenant: TenantFixture;
let admin: Session;
let worker: { id: string };

const ledgerOf = async (): Promise<Ledger> => {
  const response = await api("GET", `/nom/overtime/weekly?date=${DAY}`, { token: admin.token });
  expectStatus(response, 200, "semana de horas extra");
  const row = (response.body as unknown as Ledger[]).find((ledger) => ledger.userId === worker.id);
  assert.ok(row, "la persona tiene su fila de la semana");
  return row;
};

const decide = (status: "APPROVED" | "REJECTED") =>
  api("POST", "/overtime/approvals", {
    token: admin.token,
    body: { filters: { period: "WEEK", date: DAY }, items: [{ userId: worker.id, date: DAY }], status },
  });

before(async () => {
  await setupSuite();
  tenant = await createTenant();
  admin = await clientSession("CLIENT_ADMIN", { tenant });

  const employeeNumber = unique("EXTRA");
  const user = await createUser({ tenantId: tenant.id, role: "CLIENT_STAFF", employeeNumber, jobTitle: "Panadero" });
  worker = { id: user.id };
  const { prismaClient } = await import("@core/config/database");
  const { runWithTenant } = await import("@core/tenancy/context");
  await runWithTenant(tenant.id, () =>
    prismaClient.timeClockEmployee.create({ data: { tenantId: tenant.id, employeeNumber, userId: user.id } })
  );

  const schedule = await api("POST", "/schedules", {
    token: admin.token,
    body: {
      name: "Jueves 9 a 5",
      days: [{ weekday: 4, startTime: "09:00", endTime: "17:00", splitStartTime: null, splitEndTime: null, restDay: false }],
    },
  });
  expectStatus(schedule, 201, "alta de horario");
  const assigned = await api("POST", "/schedules/assignments", {
    token: admin.token,
    body: { scheduleId: (schedule.body as { id: string }).id, userIds: [user.id], from: "2026-11-01" },
  });
  expectStatus(assigned, 201, "asignación");

  const name = user.username.toUpperCase();
  await createPunch(tenant.id, { employeeNumber, name, occurredAt: ENTRY });
  await createPunch(tenant.id, { employeeNumber, name, occurredAt: EXIT });
});

after(async () => {
  await stopSuite();
});

test("la semana solo cuenta el extra aprobado y se confirma sin pendientes", async () => {
  const pending = await ledgerOf();
  assert.equal(pending.otDoubleMin, 0, "el extra por aprobar todavía no cuenta");

  const early = await api("POST", `/nom/overtime/weekly/${pending.id}/confirm`, { token: admin.token });
  expectError(early, 409, "WEEKLY_OVERTIME_PENDING_DAYS", "confirmar con días por aprobar");

  expectStatus(await decide("APPROVED"), 200, "aprobación del día");
  const approved = await ledgerOf();
  assert.equal(approved.otDoubleMin, 170, "lo aprobado (3 h menos 10 min de tolerancia de salida) cuenta al doble");

  const confirmed = await api("POST", `/nom/overtime/weekly/${approved.id}/confirm`, { token: admin.token });
  expectStatus(confirmed, 200, "confirmación de la semana");
  assert.equal((confirmed.body as unknown as Ledger).status, "CONFIRMED");

  expectError(await decide("REJECTED"), 409, "OVERTIME_WEEK_CONFIRMED", "decidir un día de una semana confirmada");
  assert.equal((await ledgerOf()).otDoubleMin, 170, "la semana confirmada no cambia");
});

test("el extra rechazado no cuenta en la semana", async () => {
  const { prismaClient } = await import("@core/config/database");
  const { runWithTenant } = await import("@core/tenancy/context");
  await runWithTenant(tenant.id, async () => {
    await prismaClient.weeklyOvertimeLedger.updateMany({ where: { userId: worker.id }, data: { status: "DRAFT" } });
  });
  expectStatus(await decide("REJECTED"), 200, "rechazo del día");
  assert.equal((await ledgerOf()).otDoubleMin, 0);
});
