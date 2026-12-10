import { test } from "node:test";
import assert from "node:assert/strict";
import { canGrantClientAdmin, changesClientAdmin, isRoleAllowedFor } from "./roles";

test("personal de un cliente: solo roles de cliente", () => {
  for (const role of ["CLIENT_ADMIN", "HUMAN_RESOURCES", "CLIENT_STAFF"]) assert.equal(isRoleAllowedFor(role, "tenant-a"), true, role);
  for (const role of ["ADMIN", "SUPPORT"]) assert.equal(isRoleAllowedFor(role, "tenant-a"), false, role);
});

test("administrador del cliente: solo plataforma lo da o lo quita", () => {
  assert.equal(canGrantClientAdmin(["ADMIN"]), true);
  assert.equal(canGrantClientAdmin(["SUPPORT"]), true);
  assert.equal(canGrantClientAdmin(["CLIENT_ADMIN"]), false);
  assert.equal(canGrantClientAdmin(["HUMAN_RESOURCES", "CLIENT_STAFF"]), false);
  assert.equal(changesClientAdmin([], ["CLIENT_ADMIN"]), true);
  assert.equal(changesClientAdmin(["CLIENT_ADMIN"], ["CLIENT_STAFF"]), true);
  assert.equal(changesClientAdmin(["CLIENT_ADMIN"], ["CLIENT_ADMIN", "HUMAN_RESOURCES"]), false);
  assert.equal(changesClientAdmin(["CLIENT_STAFF"], ["HUMAN_RESOURCES"]), false);
});

test("plataforma (sin cliente): sin restricción de esta regla", () => {
  assert.equal(isRoleAllowedFor("ADMIN", null), true);
  assert.equal(isRoleAllowedFor("SUPPORT", undefined), true);
});
