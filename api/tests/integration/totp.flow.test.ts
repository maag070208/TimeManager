/**
 * Flujo completo de la verificación en dos pasos (TOTP) del equipo de
 * plataforma: login con reto, alta con QR, confirmación, verificación con TOTP y
 * con código de respaldo, regeneración de respaldos y desactivación.
 *
 * La obligatoriedad (`TOTP_ENFORCED`) está apagada en `NODE_ENV=test` para no
 * romper el resto de las suites; ESTE archivo la enciende antes de importar la
 * app, que es lo que prueba el candado real de producción.
 */
process.env.TOTP_ENFORCED = "1";

import { after, before, describe, test } from "node:test";
import assert from "node:assert/strict";
import { api, createTenant, createUser, DEFAULT_PASSWORD, expectError, expectStatus, setupSuite, stopSuite } from "./harness";
import { totpCode } from "@core/utils/totp";

before(async () => {
  await setupSuite();
});

after(async () => {
  await stopSuite();
});

/** Payload de un JWT (sin validar la firma: aquí solo se inspeccionan claims). */
const jwtPayload = (token: string): Record<string, unknown> =>
  JSON.parse(Buffer.from(token.split(".")[1], "base64url").toString("utf8"));

const platformAdmin = () => createUser({ tenantId: null, role: "ADMIN" });

const loginOf = (username: string, password = DEFAULT_PASSWORD) =>
  api("POST", "/auth/login", { body: { username, password } });

const enrollOf = (enrollmentToken: string) =>
  api("POST", "/auth/totp/enroll", { body: { enrollmentToken } });

const confirmOf = (enrollmentToken: string, code: string) =>
  api("POST", "/auth/totp/enroll/confirm", { body: { enrollmentToken, code } });

const verifyOf = (challengeToken: string, code: string) =>
  api("POST", "/auth/totp/verify", { body: { challengeToken, code } });

const dbUser = async (id: string) => {
  const client = await (await import("@core/config/database")).prismaClient;
  return client.user.findUnique({ where: { id } });
};

/** Alta completa: login → enroll → confirm, con el código TOTP del momento. */
const enrollPlatformAdmin = async () => {
  const user = await platformAdmin();
  const login = await loginOf(user.username);
  expectStatus(login, 200, "login con alta pendiente");
  const enrollmentToken = login.body?.enrollmentToken as string;
  const enroll = await enrollOf(enrollmentToken);
  expectStatus(enroll, 200, "enroll");
  const secret = enroll.body?.secret as string;
  const confirm = await confirmOf(enrollmentToken, totpCode(secret, Date.now()));
  expectStatus(confirm, 200, "confirm");
  return {
    user,
    secret,
    token: confirm.body?.token as string,
    refreshToken: confirm.body?.refreshToken as string,
    backupCodes: confirm.body?.backupCodes as string[],
  };
};

describe("2FA TOTP de plataforma", () => {
  test("el login de plataforma sin TOTP pide configurarlo y no entrega sesión", async () => {
    const user = await platformAdmin();
    const response = await loginOf(user.username);
    expectStatus(response, 200, "login de plataforma con 2FA");
    assert.equal(response.body?.totpRequired, "enroll");
    assert.equal(typeof response.body?.enrollmentToken, "string");
    assert.equal(response.body?.token, undefined, "no hay sesión antes de configurar el TOTP");
    assert.equal(response.body?.user, undefined);
    const claims = jwtPayload(response.body?.enrollmentToken as string);
    assert.equal(claims.purpose, "totp");
    assert.equal(claims.stage, "enroll");
    assert.equal((claims.exp as number) - (claims.iat as number), 300);
  });

  test("el alta devuelve secreto, URI del QR y lo guarda cifrado; es idempotente", async () => {
    const user = await platformAdmin();
    const login = await loginOf(user.username);
    const enrollmentToken = login.body?.enrollmentToken as string;

    const first = await enrollOf(enrollmentToken);
    expectStatus(first, 200, "enroll");
    const secret = first.body?.secret as string;
    assert.match(secret, /^[A-Z2-7]{32}$/);
    assert.equal(
      first.body?.otpauthUri,
      `otpauth://totp/CheckLab:${user.username}?secret=${secret}&issuer=CheckLab&algorithm=SHA1&digits=6&period=30`
    );

    const second = await enrollOf(enrollmentToken);
    expectStatus(second, 200, "segundo enroll");
    assert.equal(second.body?.secret, secret, "reabrir el alta no cambia el secreto");

    const row = await dbUser(user.id);
    assert.ok(row?.totpSecret?.startsWith("enc:"), "el secreto se guarda cifrado");
    const { openText } = await import("@core/utils/crypto");
    assert.equal(openText(row?.totpSecret), secret);
    assert.equal(row?.totpEnabledAt, null);
  });

  test("un alta pendiente cifrada con otra clave se reemplaza en lugar de fallar", async () => {
    const user = await platformAdmin();
    const { encryptSecret } = await import("@core/utils/crypto");
    const foreign = `enc:${encryptSecret("JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP", { encryptionKey: Buffer.alloc(32, 7).toString("base64") })}`;
    const client = await (await import("@core/config/database")).prismaClient;
    await client.user.update({ where: { id: user.id }, data: { totpSecret: foreign } });

    const login = await loginOf(user.username);
    const enrollmentToken = login.body?.enrollmentToken as string;
    const enroll = await enrollOf(enrollmentToken);
    expectStatus(enroll, 200, "enroll con secreto ilegible");
    const secret = enroll.body?.secret as string;
    assert.match(secret, /^[A-Z2-7]{32}$/);

    const confirm = await confirmOf(enrollmentToken, totpCode(secret, Date.now()));
    expectStatus(confirm, 200, "confirm con el secreto nuevo");
  });

  test("un código inválido no confirma el alta", async () => {
    const user = await platformAdmin();
    const login = await loginOf(user.username);
    const enrollmentToken = login.body?.enrollmentToken as string;
    const enroll = await enrollOf(enrollmentToken);
    const futureCode = totpCode(enroll.body?.secret as string, Date.now() + 10 * 60_000);

    const response = await confirmOf(enrollmentToken, futureCode);
    expectError(response, 401, "TOTP_CODE_INVALID", "código inválido al confirmar");
    assert.equal((await dbUser(user.id))?.totpEnabledAt, null);
  });

  test("confirmar entrega sesión y 8 códigos de respaldo hasheados de un solo uso", async () => {
    const user = await platformAdmin();
    const login = await loginOf(user.username);
    const enrollmentToken = login.body?.enrollmentToken as string;
    const enroll = await enrollOf(enrollmentToken);
    const secret = enroll.body?.secret as string;

    const confirm = await confirmOf(enrollmentToken, totpCode(secret, Date.now()));
    expectStatus(confirm, 200, "confirm");
    const backupCodes = confirm.body?.backupCodes as string[];
    assert.equal(backupCodes.length, 8);
    for (const code of backupCodes) assert.match(code, /^[a-z2-9]{4}-[a-z2-9]{4}$/);

    const me = await api("GET", "/auth/me", { token: confirm.body?.token as string });
    expectStatus(me, 200, "me con la sesión recién confirmada");
    assert.equal(me.body?.totpEnabled, true);
    assert.equal(me.body?.tenant, null);

    const row = await dbUser(user.id);
    assert.ok(row?.totpEnabledAt instanceof Date);
    const stored = JSON.stringify(row?.totpBackupCodes);
    for (const code of backupCodes) {
      assert.equal(stored.includes(code), false, "los respaldos no se guardan en claro");
    }
    assert.match((row?.totpBackupCodes as string[])[0], /^[a-f0-9]{64}$/);

    const again = await loginOf(user.username);
    expectStatus(again, 200, "segundo login");
    assert.equal(again.body?.totpRequired, "verify");
    assert.equal(typeof again.body?.challengeToken, "string");
    assert.equal(again.body?.token, undefined);
  });

  test("verificar con TOTP entrega la sesión normal", async () => {
    const enrolled = await enrollPlatformAdmin();
    const login = await loginOf(enrolled.user.username);
    const challengeToken = login.body?.challengeToken as string;

    const response = await verifyOf(challengeToken, totpCode(enrolled.secret, Date.now()));
    expectStatus(response, 200, "verify con TOTP");
    assert.equal(typeof response.body?.token, "string");
    assert.equal(response.body?.user?.username, enrolled.user.username);
    const me = await api("GET", "/auth/me", { token: response.body?.token as string });
    expectStatus(me, 200, "me tras verify");
  });

  test("un código de respaldo se consume (un solo uso)", async () => {
    const enrolled = await enrollPlatformAdmin();
    const [firstCode, secondCode] = enrolled.backupCodes;

    const first = await loginOf(enrolled.user.username);
    const used = await verifyOf(first.body?.challengeToken as string, firstCode);
    expectStatus(used, 200, "verify con código de respaldo");

    const second = await loginOf(enrolled.user.username);
    const reused = await verifyOf(second.body?.challengeToken as string, firstCode);
    expectError(reused, 401, "TOTP_CODE_INVALID", "código de respaldo ya usado");

    const third = await loginOf(enrolled.user.username);
    const fresh = await verifyOf(third.body?.challengeToken as string, secondCode);
    expectStatus(fresh, 200, "verify con otro código de respaldo");
  });

  test("los tokens de 2FA no sirven como sesión, refresh ni para el otro paso", async () => {
    const user = await platformAdmin();
    const login = await loginOf(user.username);
    const enrollmentToken = login.body?.enrollmentToken as string;

    expectError(
      await api("GET", "/auth/me", { token: enrollmentToken }),
      401,
      "INVALID_TOKEN",
      "token de alta como access token"
    );
    expectError(
      await api("POST", "/auth/refresh", { body: { refreshToken: enrollmentToken } }),
      401,
      "INVALID_REFRESH_TOKEN",
      "token de alta como refresh"
    );
    expectError(
      await verifyOf(enrollmentToken, "123456"),
      401,
      "TOTP_TOKEN_INVALID",
      "token de alta en el paso verify"
    );

    const enrolled = await enrollPlatformAdmin();
    const challenge = await loginOf(enrolled.user.username);
    const challengeToken = challenge.body?.challengeToken as string;
    expectError(
      await enrollOf(challengeToken),
      401,
      "TOTP_TOKEN_INVALID",
      "token de verificación en el paso enroll"
    );
    expectError(
      await enrollOf("no-es-un-jwt"),
      401,
      "TOTP_TOKEN_INVALID",
      "token de alta basura"
    );
  });

  test("un usuario de cliente entra directo aunque el 2FA esté obligatorio", async () => {
    const tenant = await createTenant();
    const user = await createUser({ tenantId: tenant.id, role: "CLIENT_ADMIN" });
    const response = await api("POST", "/auth/login", {
      body: { username: user.username, password: DEFAULT_PASSWORD, tenant: tenant.slug },
    });
    expectStatus(response, 200, "login de cliente con TOTP_ENFORCED=1");
    assert.equal(typeof response.body?.token, "string");
    assert.equal(response.body?.totpRequired, undefined);
  });

  test("regenerar respaldos y desactivar exigen contraseña y código vigente", async () => {
    const enrolled = await enrollPlatformAdmin();

    expectError(
      await api("POST", "/auth/totp/backup-codes", {
        token: enrolled.token,
        body: { password: "otra-cosa", code: totpCode(enrolled.secret, Date.now()) },
      }),
      400,
      "INVALID_PASSWORD",
      "respaldos con contraseña incorrecta"
    );

    const rotated = await api("POST", "/auth/totp/backup-codes", {
      token: enrolled.token,
      body: { password: DEFAULT_PASSWORD, code: totpCode(enrolled.secret, Date.now()) },
    });
    expectStatus(rotated, 200, "rotar respaldos");
    const newCodes = rotated.body?.backupCodes as string[];
    assert.equal(newCodes.length, 8);
    assert.notEqual(newCodes[0], enrolled.backupCodes[0]);

    expectError(
      await api("POST", "/auth/totp/disable", {
        token: enrolled.token,
        body: { password: DEFAULT_PASSWORD, code: totpCode(enrolled.secret, Date.now() + 10 * 60_000) },
      }),
      401,
      "TOTP_CODE_INVALID",
      "desactivar con código inválido"
    );

    expectStatus(
      await api("POST", "/auth/totp/disable", {
        token: enrolled.token,
        body: { password: DEFAULT_PASSWORD, code: totpCode(enrolled.secret, Date.now()) },
      }),
      204,
      "desactivar el 2FA"
    );

    const row = await dbUser(enrolled.user.id);
    assert.equal(row?.totpSecret, null);
    assert.equal(row?.totpEnabledAt, null);
    assert.equal(row?.totpBackupCodes, null);

    // El token viejo ya no opera: la cuenta de plataforma debe reconfigurar el 2FA.
    expectError(
      await api("GET", "/auth/me", { token: enrolled.token }),
      403,
      "TOTP_REQUIRED",
      "token viejo sin 2FA activo"
    );
    expectError(
      await api("POST", "/auth/totp/disable", {
        token: enrolled.token,
        body: { password: DEFAULT_PASSWORD, code: "123456" },
      }),
      409,
      "TOTP_NOT_ENABLED",
      "desactivar sin 2FA activo"
    );

    const again = await loginOf(enrolled.user.username);
    assert.equal(again.body?.totpRequired, "enroll", "tras desactivar, el login vuelve a pedir el alta");
  });
});
