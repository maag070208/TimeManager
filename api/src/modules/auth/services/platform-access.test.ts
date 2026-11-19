import { test } from "node:test";
import assert from "node:assert/strict";
import { platformLoginAllowed } from "./platform-access";

test("la app interna entra sin empresa identificándose como plataforma", () => {
  assert.equal(platformLoginAllowed({ clientVersion: "app/1.0.0 (10000)", appVariant: "platform" }), true);
  assert.equal(platformLoginAllowed({ clientVersion: "app/1.0.0", appVariant: " PLATFORM " }), true);
});

test("la app de clientes no puede pedir el login de plataforma", () => {
  assert.equal(platformLoginAllowed({ clientVersion: "app/1.0.0 (10000)" }), false);
  assert.equal(platformLoginAllowed({ clientVersion: "app/1.0.0", appVariant: "client" }), false);
});

test("la web y las herramientas internas siguen entrando sin empresa", () => {
  assert.equal(platformLoginAllowed({ clientVersion: "web/1.0.0" }), true);
  assert.equal(platformLoginAllowed({}), true);
  assert.equal(platformLoginAllowed({ appVariant: "platform" }), true);
});

test("el login con empresa no se filtra (es el de clientes)", () => {
  assert.equal(platformLoginAllowed({ tenant: "acme", clientVersion: "app/1.0.0" }), true);
  assert.equal(platformLoginAllowed({ tenant: "acme", clientVersion: "app/1.0.0", appVariant: "client" }), true);
});
