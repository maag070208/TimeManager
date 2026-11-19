import { test } from "node:test";
import assert from "node:assert/strict";
import { isPlatformTwoFactorAccount, totpLoginStage } from "./totp-policy";

const enabled = new Date("2026-01-01T00:00:00.000Z");

test("las cuentas de cliente nunca pasan por el 2FA", () => {
  const clientAdmin = { tenantId: "tenant-1", role: "CLIENT_ADMIN", enabledAt: null };
  assert.equal(isPlatformTwoFactorAccount(clientAdmin), false);
  assert.equal(totpLoginStage(clientAdmin, true), null);
  assert.equal(totpLoginStage(clientAdmin, false), null);
});

test("plataforma sin TOTP confirmado pide configurarlo (enroll)", () => {
  assert.equal(totpLoginStage({ tenantId: null, role: "ADMIN", enabledAt: null }, true), "enroll");
  assert.equal(totpLoginStage({ tenantId: null, role: "SUPPORT", enabledAt: null }, true), "enroll");
});

test("plataforma con TOTP activo pide el código (verify)", () => {
  assert.equal(totpLoginStage({ tenantId: null, role: "ADMIN", enabledAt: enabled }, true), "verify");
  assert.equal(totpLoginStage({ tenantId: null, role: "SUPPORT", enabledAt: enabled }, true), "verify");
});

test("con TOTP_ENFORCED apagado la plataforma entra sin segundo paso", () => {
  assert.equal(totpLoginStage({ tenantId: null, role: "ADMIN", enabledAt: null }, false), null);
  assert.equal(totpLoginStage({ tenantId: null, role: "SUPPORT", enabledAt: enabled }, false), null);
});

test("los demás roles de plataforma no usan 2FA", () => {
  for (const role of ["CLIENT_STAFF", "HUMAN_RESOURCES", "EMPLOYEE"]) {
    assert.equal(totpLoginStage({ tenantId: null, role, enabledAt: null }, true), null, role);
  }
});
