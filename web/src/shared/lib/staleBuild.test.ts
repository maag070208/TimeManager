import { test } from "node:test";
import assert from "node:assert/strict";
import { isStaleBuildError, shouldReload } from "./staleBuild";

test("reconoce un archivo de la versión anterior en Chrome, Safari y Firefox", () => {
  assert.equal(isStaleBuildError(new TypeError("Failed to fetch dynamically imported module: https://checklab.axzy.dev/assets/TimeClockReportPage-Ch2_mWIz.js")), true);
  assert.equal(isStaleBuildError(new TypeError("Importing a module script failed.")), true);
  assert.equal(isStaleBuildError(new TypeError("error loading dynamically imported module")), true);
  assert.equal(isStaleBuildError(new Error("Cannot read properties of undefined")), false);
});

test("recarga una vez y no entra en ciclo si vuelve a fallar enseguida", () => {
  assert.equal(shouldReload(null, 1_000_000), true);
  assert.equal(shouldReload(1_000_000, 1_010_000), false);
  assert.equal(shouldReload(1_000_000, 1_040_000), true);
});
