import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import es from "../../shared/i18n/locales/es/audit.json" with { type: "json" };
import en from "../../shared/i18n/locales/en/audit.json" with { type: "json" };

const apiSrc = fileURLToPath(new URL("../../../../api/src/", import.meta.url));
const files = (dir: string): string[] =>
  readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) return files(path);
    return name.endsWith(".ts") && !name.endsWith(".test.ts") ? [path] : [];
  });

/** Códigos que el API manda a la bitácora: los literales en `action: …` (incluye ternarios). */
const auditActions = (): string[] => {
  const found = new Set<string>();
  for (const file of files(apiSrc)) {
    const lines = readFileSync(file, "utf8").split("\n");
    lines.forEach((line, index) => {
      const scope = /\baction:\s*$/.test(line) ? `${line} ${lines[index + 1] ?? ""}` : line;
      if (!/\baction:/.test(scope)) return;
      for (const [, code] of scope.matchAll(/"([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+)"/g)) {
        if (!code.startsWith("INVALID_")) found.add(code);
      }
    });
  }
  return [...found].sort();
};

test("cada acción de la bitácora tiene su texto en español y en inglés", () => {
  const actions = auditActions();
  assert.ok(actions.length > 50, "no se encontraron las acciones del API");
  assert.deepEqual(actions.filter((code) => !(code in es.actions)), [], "faltan en es/audit.json");
  assert.deepEqual(actions.filter((code) => !(code in en.actions)), [], "faltan en en/audit.json");
});
