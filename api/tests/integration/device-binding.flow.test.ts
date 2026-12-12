/**
 * Teléfono registrado: cada persona checa desde su propio teléfono y cada
 * checada va firmada por una llave del chip seguro que exige huella o Face ID.
 */
import { after, before, describe, test } from "node:test";
import assert from "node:assert/strict";
import { generateKeyPairSync, randomUUID, sign, type KeyObject } from "node:crypto";
import { api, clientSession, createTenant, createUser, expectError, expectStatus, login, setupSuite, stopSuite } from "./harness";
import { punchSigningPayload } from "@modules/nom/services/device-signature";

const db = async () => (await import("@core/config/database")).prismaClient;

const phone = (hardwareId = randomUUID()) => {
  const { publicKey, privateKey } = generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  return {
    privateKey,
    body: {
      hardwareId,
      publicKey: publicKey.export({ format: "der", type: "spki" }).toString("base64"),
      platform: "ANDROID",
      model: "Pixel 8",
      biometric: true,
    },
  };
};

const signed = (privateKey: KeyObject, userId: string, deviceId: string, type = "ENTRY") => {
  const clientEventId = randomUUID();
  const payload = punchSigningPayload({ userId, deviceId, clientEventId, type });
  return { type, clientEventId, device: { id: deviceId, signature: sign("sha256", Buffer.from(payload), privateKey).toString("base64") } };
};

const APP = { "X-Punch-Source": "APP" };
const punch = (token: string, body: Record<string, unknown>, headers?: Record<string, string>) =>
  api("POST", "/nom/me/punch", { token, body, headers });

const setup = async () => {
  const tenant = await createTenant();
  const client = await db();
  await client.tenant.update({ where: { id: tenant.id }, data: { punchChannels: ["WEB", "APP"] } });
  const { forgetTenantPunchChannels } = await import("@core/utils/tenant-punch-channels");
  forgetTenantPunchChannels(tenant.id);
  const hr = await clientSession("CLIENT_ADMIN", { tenant });
  expectStatus(
    await api("PUT", "/nom/config", { token: hr.token, body: { remotePunchEnabled: true, blockRemoteWithoutAgreement: false, lunchPunchEnabled: false } }),
    200,
    "config"
  );
  const person = async () => {
    const user = await createUser({ tenantId: tenant.id, role: "CLIENT_STAFF" });
    const session = await login({ username: user.username, tenant: tenant.slug });
    return { id: user.id, token: session.token };
  };
  return { tenant, hr, person };
};

before(async () => {
  await setupSuite();
});
after(async () => {
  await stopSuite();
});

describe("teléfono registrado", () => {
  test("el primer teléfono queda activo y un teléfono no puede ser de dos personas", async () => {
    const { person } = await setup();
    const ana = await person();
    const beto = await person();
    const anaPhone = phone();

    const first = await api("POST", "/nom/me/device", { token: ana.token, body: anaPhone.body });
    expectStatus(first, 200, "alta del teléfono");
    assert.equal(first.body?.device?.status, "ACTIVE");
    assert.equal(first.body?.required, false);

    const again = await api("POST", "/nom/me/device", { token: ana.token, body: anaPhone.body });
    assert.equal(again.body?.device?.id, first.body?.device?.id, "registrar otra vez es idempotente");

    // Beto entra con su cuenta en el teléfono de Ana: es el mismo teléfono.
    const borrowed = phone(anaPhone.body.hardwareId);
    expectError(
      await api("POST", "/nom/me/device", { token: beto.token, body: borrowed.body }),
      409,
      "DEVICE_BELONGS_TO_OTHER_PERSON",
      "teléfono ajeno"
    );
  });

  test("con «exigir teléfono» solo pasa la checada firmada por el teléfono activo", async () => {
    const { hr, person } = await setup();
    const ana = await person();
    const beto = await person();
    const anaPhone = phone();
    const reg = await api("POST", "/nom/me/device", { token: ana.token, body: anaPhone.body });
    const deviceId = reg.body.device.id as string;

    expectStatus(
      await api("PUT", `/nom/devices/users/${ana.id}/requirement`, { token: hr.token, body: { required: true } }),
      200,
      "RH exige teléfono"
    );

    expectError(await punch(ana.token, { type: "ENTRY", clientEventId: randomUUID() }), 403, "DEVICE_REQUIRED", "web bloqueada");
    expectError(
      await punch(ana.token, { type: "ENTRY", clientEventId: randomUUID() }, APP),
      403,
      "DEVICE_SIGNATURE_REQUIRED",
      "app sin firma"
    );

    // Beto con el usuario y contraseña de Ana, en su propio teléfono: firma con otra llave.
    const betoPhone = phone();
    expectError(
      await punch(ana.token, signed(betoPhone.privateKey, ana.id, deviceId), APP),
      403,
      "DEVICE_SIGNATURE_INVALID",
      "firma de otro teléfono"
    );

    // Una firma válida de Ana no respalda una checada en la cuenta de Beto.
    const betoPunch = await punch(beto.token, signed(anaPhone.privateKey, ana.id, deviceId), APP);
    expectStatus(betoPunch, 201, "Beto no tiene «exigir teléfono»");
    assert.equal(betoPunch.body?.punch?.deviceVerified, false, "el teléfono de Ana no respalda a Beto");

    const ok = await punch(ana.token, signed(anaPhone.privateKey, ana.id, deviceId), APP);
    expectStatus(ok, 201, "checada firmada");
    assert.equal(ok.body?.punch?.deviceVerified, true);
  });

  test("un teléfono nuevo queda pendiente hasta que RH lo aprueba, y la baja lo bloquea", async () => {
    const { hr, person } = await setup();
    const ana = await person();
    const oldPhone = phone();
    await api("POST", "/nom/me/device", { token: ana.token, body: oldPhone.body });
    await api("PUT", `/nom/devices/users/${ana.id}/requirement`, { token: hr.token, body: { required: true } });

    const newPhone = phone();
    const pending = await api("POST", "/nom/me/device", { token: ana.token, body: newPhone.body });
    assert.equal(pending.body?.device?.status, "PENDING");
    const newId = pending.body.device.id as string;
    expectError(await punch(ana.token, signed(newPhone.privateKey, ana.id, newId), APP), 403, "DEVICE_NOT_ACTIVE", "pendiente");

    const list = await api("GET", `/nom/devices/users/${ana.id}`, { token: hr.token });
    expectStatus(list, 200, "RH ve los teléfonos");
    assert.equal(list.body?.required, true);
    assert.deepEqual(list.body?.devices?.map((d: { status: string }) => d.status), ["PENDING", "ACTIVE"]);

    expectStatus(await api("POST", `/nom/devices/${newId}/approve`, { token: hr.token }), 200, "aprobar");
    expectStatus(await punch(ana.token, signed(newPhone.privateKey, ana.id, newId), APP), 201, "checa con el nuevo");
    const after = await api("GET", `/nom/devices/users/${ana.id}`, { token: hr.token });
    assert.deepEqual(after.body?.devices?.map((d: { status: string }) => d.status), ["ACTIVE", "REVOKED"], "el anterior se da de baja");

    expectStatus(await api("POST", `/nom/devices/${newId}/revoke`, { token: hr.token }), 200, "baja");
    expectError(await punch(ana.token, signed(newPhone.privateKey, ana.id, newId, "EXIT"), APP), 403, "DEVICE_NOT_ACTIVE", "dado de baja");
  });

  test("sin «exigir teléfono» la checada sigue igual y el empleado no administra teléfonos", async () => {
    const { person } = await setup();
    const ana = await person();
    const web = await punch(ana.token, { type: "ENTRY", clientEventId: randomUUID() });
    expectStatus(web, 201, "checada web");
    assert.equal(web.body?.punch?.deviceVerified, false);
    expectStatus(await api("GET", `/nom/devices/users/${ana.id}`, { token: ana.token }), 403, "sin permiso de RH");
  });
});
