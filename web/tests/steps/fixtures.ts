import { test as base } from "playwright-bdd";
import type { CreatedTenant } from "../e2e/platform-kit";

/** Datos que un escenario va dejando entre pasos (uno nuevo por escenario). */
interface Escenario {
  cliente?: CreatedTenant;
  concepto?: string;
  puesto?: string;
  departamento?: string;
  personaId?: string;
}

export const test = base.extend<{ escenario: Escenario }>({
  escenario: async ({}, use) => {
    await use({});
  },
});
