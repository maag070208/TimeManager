/**
 * Fase 2: convenio de distribución (RJ-01) y jornada diaria/tope 12 h (RJ-08).
 */
import { after, before, describe, test } from "node:test";
import assert from "node:assert/strict";
import {
  api,
  clientSession,
  createTenant,
  createUser,
  expectError,
  expectStatus,
  login,
  setupSuite,
  stopSuite,
} from "./harness";
import { localDateKey } from "@core/utils/timezone";

const getDb = async () => (await import("@core/config/database")).prismaClient;
const TZ = "America/Mexico_City";
const day = (weekday: number, startTime: string, endTime: string) => ({
  weekday,
  startTime,
  endTime,
  splitStartTime: null,
  splitEndTime: null,
  restDay: false,
});

let today = "";

before(async () => {
  await setupSuite();
  // Último día hábil (lun–vie): el horario de prueba no trabaja en fin de semana.
  const now = new Date();
  for (;;) {
    today = localDateKey(now, TZ);
    const weekday = new Date(`${today}T12:00:00Z`).getUTCDay();
    if (weekday !== 0 && weekday !== 6) break;
    now.setTime(now.getTime() - 24 * 60 * 60 * 1000);
  }
});

after(async () => {
  await stopSuite();
});

describe("convenio art. 58 y jornada diaria", () => {
  test("bloquea un horario con día mayor a 12 h", async () => {
    const tenant = await createTenant();
    const admin = await clientSession("CLIENT_ADMIN", { tenant });
    const created = await api("POST", "/schedules", {
      token: admin.token,
      body: {
        name: "Jornada 13 h",
        mealBreakMin: 0,
        days: [1, 2, 3, 4, 5].map((weekday) => day(weekday, "09:00", "22:00")),
      },
    });
    expectError(created, 400, "SCHEDULE_ILLEGAL", "día mayor al tope de 12 h");
  });

  test("sin convenio la jornada ordinaria se topa a 8 h y el exceso es extra", async () => {
    const tenant = await createTenant();
    const admin = await clientSession("CLIENT_ADMIN", { tenant });
    const worker = await createUser({
      tenantId: tenant.id,
      role: "CLIENT_STAFF",
      employeeNumber: `DIST-${Date.now()}`,
    });

    const schedule = await api("POST", "/schedules", {
      token: admin.token,
      body: {
        name: "Turno 9 h",
        mealBreakMin: 0,
        minOvertimeMin: 60,
        days: [1, 2, 3, 4, 5].map((weekday) => day(weekday, "09:00", "18:00")),
      },
    });
    expectStatus(schedule, 201, "horario de 9 h");
    const assigned = await api("POST", "/schedules/assignments", {
      token: admin.token,
      body: { scheduleId: schedule.body?.id, userIds: [worker.id], from: today },
    });
    expectStatus(assigned, 201, "asignación");

    const client = await getDb();
    const employeeNumber = `DIST-${Date.now()}`;
    await client.timeClockEmployee.create({
      data: { tenantId: tenant.id, employeeNumber, userId: worker.id },
    });
    await client.timeClockPunch.createMany({
      data: [
        {
          tenantId: tenant.id,
          clockSerial: "DIST-CLOCK",
          serialNo: 1,
          employeeNumber,
          name: "Trabajador Convenio",
          method: "FACE",
          minor: 75,
          occurredAt: new Date(`${today}T09:00:00-06:00`),
        },
        {
          tenantId: tenant.id,
          clockSerial: "DIST-CLOCK",
          serialNo: 2,
          employeeNumber,
          name: "Trabajador Convenio",
          method: "FACE",
          minor: 75,
          occurredAt: new Date(`${today}T18:00:00-06:00`),
        },
      ],
    });

    const report = await api("POST", "/schedules/weekly-attendance", {
      token: admin.token,
      body: { date: today, refresh: true },
    });
    expectStatus(report, 200, "reporte sin convenio");
    const row = (report.body?.rows as Array<{ userId: string; totals: { extraMin: number; scheduledMin: number } }>).find(
      (candidate) => candidate.userId === worker.id
    );
    assert.ok(row, "persona en el reporte");
    assert.equal(row!.totals.scheduledMin, 480, "la jornada de hoy se topa a 8 h");
    assert.equal(row!.totals.extraMin, 60, "la hora extra diaria se detecta");

    // D-1: un convenio colectivo sin sindicato se rechaza.
    const badCollective = await api("POST", "/nom/distribution-agreements", {
      token: admin.token,
      body: {
        userId: worker.id,
        kind: "COLECTIVO",
        party: "WORKER",
        effectiveFrom: today,
        evidenceText: "Convenio colectivo sin representación sindical (debe rechazarse).",
      },
    });
    expectError(badCollective, 400, "AGREEMENT_UNION_REQUIRED", "colectivo sin sindicato");

    const agreement = await api("POST", "/nom/distribution-agreements", {
      token: admin.token,
      body: {
        userId: worker.id,
        kind: "INDIVIDUAL",
        party: "WORKER",
        effectiveFrom: today,
        evidenceText: "Convenio individual de distribución de jornada firmado por ambas partes.",
      },
    });
    expectStatus(agreement, 201, "convenio de distribución");
    const workerSession = await login({ username: worker.username, tenant: tenant.slug });
    const mine = await api("GET", "/nom/me/distribution-agreements", { token: workerSession.token });
    expectStatus(mine, 200, "convenios del trabajador");
    const pending = (mine.body as Array<{ id: string; acceptedAt: string | null }>).find(
      (row) => row.id === agreement.body?.id
    );
    assert.equal(pending?.acceptedAt, null, "el trabajador ve su convenio pendiente");
    const accepted = await api("POST", `/nom/me/distribution-agreements/${agreement.body?.id}/accept`, {
      token: workerSession.token,
    });
    expectStatus(accepted, 200, "aceptación del convenio");

    const withAgreement = await api("POST", "/schedules/weekly-attendance", {
      token: admin.token,
      body: { date: today, refresh: true },
    });
    expectStatus(withAgreement, 200, "reporte con convenio");
    const rowWith = (withAgreement.body?.rows as Array<{ userId: string; totals: { extraMin: number; scheduledMin: number } }>).find(
      (candidate) => candidate.userId === worker.id
    );
    assert.equal(rowWith!.totals.scheduledMin, 540, "con convenio se reconoce la jornada de 9 h");
    assert.equal(rowWith!.totals.extraMin, 0, "sin exceso sobre lo convenido");
  });
  test("convenio con comida trabajada (art. 64): la comida del horario se vuelve jornada", async () => {
    const tenant = await createTenant();
    const admin = await clientSession("CLIENT_ADMIN", { tenant });
    const worker = await createUser({ tenantId: tenant.id, role: "CLIENT_STAFF", employeeNumber: `MEAL-${Date.now()}` });
    const schedule = await api("POST", "/schedules", {
      token: admin.token,
      body: { name: "Oficina con comida", mealBreakMin: 60, minOvertimeMin: 60, days: [1, 2, 3, 4, 5].map((weekday) => day(weekday, "09:00", "18:00")) },
    });
    expectStatus(schedule, 201, "horario con 1 h de comida");
    expectStatus(
      await api("POST", "/schedules/assignments", { token: admin.token, body: { scheduleId: schedule.body?.id, userIds: [worker.id], from: today } }),
      201,
      "asignación"
    );
    const client = await getDb();
    const employeeNumber = `MEAL-${Date.now()}`;
    await client.timeClockEmployee.create({ data: { tenantId: tenant.id, employeeNumber, userId: worker.id } });
    await client.timeClockPunch.createMany({
      data: [9, 18].map((hour, index) => ({
        tenantId: tenant.id,
        clockSerial: "MEAL-CLOCK",
        serialNo: index + 1,
        employeeNumber,
        name: "Sin salida a comer",
        method: "FACE",
        minor: 75,
        occurredAt: new Date(`${today}T${String(hour).padStart(2, "0")}:00:00-06:00`),
      })),
    });
    const scheduledOf = async () => {
      const report = await api("POST", "/schedules/weekly-attendance", { token: admin.token, body: { date: today, refresh: true } });
      expectStatus(report, 200, "reporte semanal");
      return (report.body?.rows as Array<{ userId: string; totals: { scheduledMin: number } }>).find((row) => row.userId === worker.id)!.totals.scheduledMin;
    };
    assert.equal(await scheduledOf(), 480, "sin convenio se descuenta la hora de comida");

    const onSchedule = await api("POST", "/nom/distribution-agreements", {
      token: admin.token,
      body: { scheduleId: schedule.body?.id, kind: "INDIVIDUAL", effectiveFrom: today, mealCountsAsWorked: true, evidenceText: "Toda la oficina come en su lugar de trabajo." },
    });
    expectError(onSchedule, 400, "AGREEMENT_TARGET_REQUIRED", "el acuerdo individual es de una persona");

    const agreement = await api("POST", "/nom/distribution-agreements", {
      token: admin.token,
      body: { userId: worker.id, kind: "INDIVIDUAL", effectiveFrom: today, mealCountsAsWorked: true, evidenceText: "Atiende el mostrador a la hora de comida y no puede salir." },
    });
    expectStatus(agreement, 201, "convenio con comida trabajada");
    assert.equal(await scheduledOf(), 480, "sin aceptar todavía no cuenta");

    const workerSession = await login({ username: worker.username, tenant: tenant.slug });
    const mine = await api("GET", "/nom/me/distribution-agreements", { token: workerSession.token });
    assert.equal((mine.body as Array<{ id: string; mealCountsAsWorked: boolean }>).find((row) => row.id === agreement.body?.id)?.mealCountsAsWorked, true, "la persona ve la marca antes de aceptar");
    expectStatus(await api("POST", `/nom/me/distribution-agreements/${agreement.body?.id}/accept`, { token: workerSession.token }), 200, "aceptación");
    assert.equal(await scheduledOf(), 540, "aceptado, la comida cuenta como jornada");
  });
  test("acuerdo de grupo: aplica a quien tiene el horario, sin aceptación, y gana lo más favorable", async () => {
    const tenant = await createTenant();
    const admin = await clientSession("CLIENT_ADMIN", { tenant });
    const ana = await createUser({ tenantId: tenant.id, role: "CLIENT_STAFF", employeeNumber: `GRP-A-${Date.now()}` });
    const beto = await createUser({ tenantId: tenant.id, role: "CLIENT_STAFF", employeeNumber: `GRP-B-${Date.now()}` });
    const counter = await api("POST", "/schedules", {
      token: admin.token,
      body: { name: "Mostrador", mealBreakMin: 60, minOvertimeMin: 60, days: [1, 2, 3, 4, 5].map((weekday) => day(weekday, "09:00", "19:00")) },
    });
    const office = await api("POST", "/schedules", {
      token: admin.token,
      body: { name: "Oficina", mealBreakMin: 60, minOvertimeMin: 60, days: [1, 2, 3, 4, 5].map((weekday) => day(weekday, "09:00", "19:00")) },
    });
    expectStatus(counter, 201, "horario de mostrador");
    expectStatus(office, 201, "horario de oficina");
    for (const [person, schedule] of [[ana, counter], [beto, office]] as const) {
      expectStatus(await api("POST", "/schedules/assignments", { token: admin.token, body: { scheduleId: schedule.body?.id, userIds: [person.id], from: today } }), 201, "asignación");
    }
    const client = await getDb();
    for (const [index, person] of [ana, beto].entries()) {
      const employeeNumber = `GRP-${index}-${Date.now()}`;
      await client.timeClockEmployee.create({ data: { tenantId: tenant.id, employeeNumber, userId: person.id } });
      await client.timeClockPunch.createMany({
        data: [9, 19].map((hour, n) => ({
          tenantId: tenant.id,
          clockSerial: `GRP-CLOCK-${index}`,
          serialNo: n + 1,
          employeeNumber,
          name: "Grupo",
          method: "FACE",
          minor: 75,
          occurredAt: new Date(`${today}T${String(hour).padStart(2, "0")}:00:00-06:00`),
        })),
      });
    }
    const scheduledOf = async () => {
      const report = await api("POST", "/schedules/weekly-attendance", { token: admin.token, body: { date: today, refresh: true } });
      expectStatus(report, 200, "reporte semanal");
      const rows = report.body?.rows as Array<{ userId: string; totals: { scheduledMin: number } }>;
      return { ana: rows.find((row) => row.userId === ana.id)!.totals.scheduledMin, beto: rows.find((row) => row.userId === beto.id)!.totals.scheduledMin };
    };
    assert.deepEqual(await scheduledOf(), { ana: 480, beto: 480 }, "sin acuerdos: 10 h menos comida, topado a 8 h");

    const empty = await api("POST", "/nom/group-agreements", {
      token: admin.token,
      body: { kind: "REGLAMENTO_INTERIOR", title: "Reglamento", summary: "Horario de mostrador con comida en el lugar.", effectiveFrom: today, scheduleIds: [] },
    });
    assert.equal(empty.status, 400, "sin horarios no hay acuerdo de grupo");

    const group = await api("POST", "/nom/group-agreements", {
      token: admin.token,
      body: {
        kind: "CONTRATO_COLECTIVO",
        title: "Contrato colectivo 2026",
        summary: "El mostrador trabaja de 9:00 a 19:00 de lunes a viernes y come sin salir del lugar.",
        reference: "Depositado el 1 de diciembre de 2026",
        distributesHours: true,
        mealCountsAsWorked: true,
        effectiveFrom: today,
        scheduleIds: [counter.body?.id],
      },
    });
    expectStatus(group, 201, "acuerdo de grupo");
    assert.equal(group.body?.hasDocument, false);
    assert.deepEqual(await scheduledOf(), { ana: 600, beto: 480 }, "solo el mostrador: reparte horas y la comida es jornada, sin que nadie acepte");

    const anaSession = await login({ username: ana.username, tenant: tenant.slug });
    const betoSession = await login({ username: beto.username, tenant: tenant.slug });
    const anaSees = await api("GET", "/nom/me/group-agreements", { token: anaSession.token });
    expectStatus(anaSees, 200, "acuerdos de grupo de Ana");
    assert.deepEqual((anaSees.body as Array<{ id: string }>).map((row) => row.id), [group.body?.id], "Ana ve el de su horario");
    const betoSees = await api("GET", "/nom/me/group-agreements", { token: betoSession.token });
    assert.deepEqual(betoSees.body, [], "Beto no lo ve: no es de su horario");
    assert.equal((await api("GET", `/nom/me/group-agreements/${group.body?.id}/document`, { token: betoSession.token })).status, 404, "Beto no baja el acta");
    assert.equal((await api("GET", "/nom/group-agreements", { token: anaSession.token })).status, 403, "el personal no administra acuerdos");

    const individual = await api("POST", "/nom/distribution-agreements", {
      token: admin.token,
      body: { userId: ana.id, kind: "INDIVIDUAL", effectiveFrom: today, mealCountsAsWorked: false, evidenceText: "Convenio individual que no menciona la comida de Ana." },
    });
    expectStatus(individual, 201, "convenio individual");
    expectStatus(await api("POST", `/nom/me/distribution-agreements/${individual.body?.id}/accept`, { token: anaSession.token }), 200, "Ana acepta");
    assert.equal((await scheduledOf()).ana, 600, "el individual no le quita la comida trabajada del grupo");

    const yesterday = new Date(new Date(`${today}T12:00:00Z`).getTime() - 86_400_000).toISOString().slice(0, 10);
    assert.equal((await api("POST", `/nom/group-agreements/${group.body?.id}/end`, { token: admin.token, body: { effectiveTo: yesterday } })).status, 400, "no termina antes de empezar");
    const ended = await api("POST", `/nom/group-agreements/${group.body?.id}/end`, { token: admin.token, body: { effectiveTo: today } });
    expectStatus(ended, 200, "termina hoy");
    const list = await api("GET", "/nom/group-agreements", { token: admin.token });
    assert.equal((list.body as Array<{ id: string; effectiveTo: string }>)[0]?.effectiveTo.slice(0, 10), today, "se conserva con su fin");
  });
});
