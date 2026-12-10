import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import es from "../../../../shared/i18n/locales/es/help.json" with { type: "json" };
import en from "../../../../shared/i18n/locales/en/help.json" with { type: "json" };
import type { HelpContent } from "./helpContent";

const src = fileURLToPath(new URL("../../../../", import.meta.url));
const files = (dir: string): string[] =>
  readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) return files(path);
    return /\.(tsx?|json)$/.test(name) && !/\.test\.ts$/.test(name) && !path.includes(`${join("locales", "")}`) ? [path] : [];
  });
const code = files(src).map((path) => readFileSync(path, "utf8")).join("\n");
const locale = (lang: string) =>
  readdirSync(join(src, "shared/i18n/locales", lang))
    .filter((name) => name !== "help.json")
    .map((name) => readFileSync(join(src, "shared/i18n/locales", lang, name), "utf8"))
    .join("\n");
const texts = { es: `${code}\n${locale("es")}`, en: `${code}\n${locale("en")}` };

const missingIn = (content: HelpContent, lang: "es" | "en") =>
  content.guides.flatMap((guide) =>
    guide.steps.flatMap((step, index) => {
      const where = `${guide.id} paso ${index + 1}`;
      const problems: string[] = [];
      if (step.target) {
        const [, prefix, id] = /^(kpi|tab)-(.+)$/.exec(step.target) ?? [];
        const found = prefix ? code.includes(`"${id}"`) : code.includes(`data-tour="${step.target}"`);
        if (!found) problems.push(`${where}: data-tour «${step.target}»`);
      }
      if (step.selector) {
        const found = [...step.selector.matchAll(/\[(name|aria-label|title)="([^"]+)"\]/g)].some(([, attr, value]) =>
          attr === "name" ? new RegExp(`name[=:]\\s*\\{?["'\`]${value}["'\`]|field(?:Int)?\\("${value}"`).test(code) : texts[lang].includes(value)
        );
        if (!found) problems.push(`${where}: ${step.selector}`);
      }
      if (step.label) {
        const options = step.label.split("|").map((option) => option.trim());
        if (!options.some((option) => texts[lang].includes(option))) problems.push(`${where}: botón «${step.label}»`);
      }
      return problems;
    })
  );

test("cada paso de las guías apunta a un botón o campo que existe (es)", () => {
  assert.deepEqual(missingIn(es as HelpContent, "es"), []);
});

test("cada paso de las guías apunta a un botón o campo que existe (en)", () => {
  assert.deepEqual(missingIn(en as HelpContent, "en"), []);
});
