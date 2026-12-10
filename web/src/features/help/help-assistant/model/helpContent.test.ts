import { test } from "node:test";
import assert from "node:assert/strict";
import { pageHelpFor, searchFaqs, searchGuides, sortGuidesFor } from "./helpContent";
import es from "../../../../shared/i18n/locales/es/help.json" with { type: "json" };
import en from "../../../../shared/i18n/locales/en/help.json" with { type: "json" };

const pages = { "/": { title: "Inicio" }, "/schedules": { title: "Horarios" }, "/schedules/assign": { title: "Asignar" } };

test("la ayuda sigue a la ruta más específica", () => {
  assert.equal(pageHelpFor(pages, "/schedules/assign")?.title, "Asignar");
  assert.equal(pageHelpFor(pages, "/schedules/12/edit")?.title, "Horarios");
  assert.equal(pageHelpFor(pages, "/schedulesx"), null);
  assert.equal(pageHelpFor(pages, "/")?.title, "Inicio");
  assert.equal(pageHelpFor(pages, "/employees"), null);
});

test("buscar ignora acentos y mayúsculas y pide todas las palabras", () => {
  const faqs = [
    { q: "¿Cómo apruebo vacaciones?", a: "En Vacaciones y permisos." },
    { q: "¿Cómo le pongo horario?", a: "En Asignar horario." },
  ];
  assert.equal(searchFaqs(faqs, "VACACIONES aprueBO").length, 1);
  assert.equal(searchFaqs(faqs, "como").length, 2);
  assert.equal(searchFaqs(faqs, "  ").length, 2);
  assert.equal(searchFaqs(faqs, "horario nomina").length, 0);
});

test("español e inglés tienen las mismas pantallas, pasos y preguntas", () => {
  assert.deepEqual(Object.keys(en.pages), Object.keys(es.pages));
  assert.equal(en.faqs.length, es.faqs.length);
  for (const key of Object.keys(es.pages) as (keyof typeof es.pages)[]) {
    const a = es.pages[key] as { tour?: { target?: string }[] };
    const b = en.pages[key] as { tour?: { target?: string }[] };
    assert.deepEqual(b.tour?.map((s) => s.target), a.tour?.map((s) => s.target), key);
  }
  assert.deepEqual(en.faqs.map((f) => f.to), es.faqs.map((f) => f.to));
});

test("las guías existen en ambos idiomas con los mismos pasos y las preguntas apuntan a guías reales", () => {
  assert.deepEqual(en.guides.map((g) => g.id), es.guides.map((g) => g.id));
  es.guides.forEach((guide, i) => {
    assert.equal(en.guides[i].route, guide.route);
    assert.deepEqual(
      en.guides[i].steps.map((s) => [(s as { target?: string }).target, Boolean((s as { click?: boolean }).click)]),
      guide.steps.map((s) => [(s as { target?: string }).target, Boolean((s as { click?: boolean }).click)]),
      guide.id
    );
  });
  const ids = new Set(es.guides.map((g) => g.id));
  for (const faq of es.faqs as { guide?: string }[]) if (faq.guide) assert.ok(ids.has(faq.guide), faq.guide);
});

test("las guías de la pantalla actual van primero", () => {
  const guides = [
    { id: "a", title: "A", route: "/employees", steps: [] },
    { id: "b", title: "B", route: "/settings/catalogs", steps: [] },
  ];
  const sorted = sortGuidesFor(guides, "/settings/catalogs");
  assert.deepEqual(sorted.here.map((g) => g.id), ["b"]);
  assert.deepEqual(sorted.others.map((g) => g.id), ["a"]);
  assert.deepEqual(searchGuides(guides, "zz").map((g) => g.id), []);
  const nested = [
    { id: "s", title: "S", route: "/schedules", steps: [] },
    { id: "p", title: "P", route: "/schedules/payroll", steps: [] },
    { id: "h", title: "H", route: "/", steps: [] },
  ];
  assert.deepEqual(sortGuidesFor(nested, "/schedules/payroll").here.map((g) => g.id), ["p"]);
  assert.deepEqual(sortGuidesFor(nested, "/schedules/12/edit").here.map((g) => g.id), ["s"]);
  assert.deepEqual(sortGuidesFor(nested, "/employees").here.map((g) => g.id), []);
});
