import { test } from "node:test";
import assert from "node:assert/strict";
import { displayName } from "./displayName";

test("un nombre en mayúsculas se muestra con mayúscula inicial", () => {
  assert.equal(displayName("MARTIN ASAEL AMARO GARCIA"), "Martin Asael Amaro Garcia");
  assert.equal(displayName("MARÍA DE LA LUZ PÉREZ-SOTO"), "María de la Luz Pérez-Soto");
});

test("un nombre con mayúsculas y minúsculas no se toca", () => {
  assert.equal(displayName("Ana Torres Díaz"), "Ana Torres Díaz");
  assert.equal(displayName("JOSÉ luis"), "JOSÉ luis");
});

test("vacío o sin letras se devuelve igual", () => {
  assert.equal(displayName(null), "");
  assert.equal(displayName("#0001"), "#0001");
});
