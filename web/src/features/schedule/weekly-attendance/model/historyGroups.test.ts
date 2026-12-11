import { test } from "node:test";
import assert from "node:assert/strict";
import { groupWeeksByMonth, monthKeyOf } from "./historyGroups";

test("la semana cae en el mes de su último día", () => {
  assert.equal(monthKeyOf("2026-11-26"), "2026-12");
  assert.equal(monthKeyOf("2026-11-19"), "2026-11");
  assert.equal(monthKeyOf("2026-12-29"), "2027-01");
});

test("agrupa por mes, de la más reciente a la más vieja aunque lleguen revueltas", () => {
  const weeks = ["2026-11-12", "2026-12-03", "2026-10-29", "2026-11-26", "2026-11-19", "2026-11-05"].map((weekStart) => ({ weekStart }));
  const groups = groupWeeksByMonth(weeks).map((g) => [g.key, g.rows.map((r) => r.weekStart)]);
  assert.deepEqual(groups, [
    ["2026-12", ["2026-12-03", "2026-11-26"]],
    ["2026-11", ["2026-11-19", "2026-11-12", "2026-11-05", "2026-10-29"]],
  ]);
});
