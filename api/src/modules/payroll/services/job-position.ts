import type { Prisma, PrismaClient } from "@prisma/client";
import { HttpError } from "@core/middlewares/error.middleware";

type Db = PrismaClient | Prisma.TransactionClient;

export interface JobPositionInput {
  payrollPositionId?: string | null;
  jobTitle?: string | null;
}

/**
 * El puesto de una persona es siempre un puesto del catálogo; `users.jobTitle`
 * guarda su nombre para los reportes. Un texto libre (importaciones, clientes
 * viejos) se busca por nombre sin importar mayúsculas y, si no existe, se da de
 * alta sin salario. `undefined` = no se toca el puesto.
 */
export async function resolveJobPosition(
  db: Db,
  tenantId: string | null | undefined,
  input: JobPositionInput
): Promise<{ payrollPositionId: string | null; jobTitle: string | null } | undefined> {
  if (input.payrollPositionId !== undefined) {
    if (!input.payrollPositionId) return { payrollPositionId: null, jobTitle: null };
    const position = await db.payrollPosition.findFirst({
      where: { id: input.payrollPositionId, ...(tenantId ? { tenantId } : {}) },
      select: { id: true, name: true, active: true },
    });
    if (!position) throw new HttpError(404, "PAYROLL_POSITION_NOT_FOUND");
    if (!position.active) throw new HttpError(400, "PAYROLL_POSITION_INACTIVE");
    return { payrollPositionId: position.id, jobTitle: position.name };
  }
  if (input.jobTitle === undefined) return undefined;
  const name = input.jobTitle?.trim();
  if (!name) return { payrollPositionId: null, jobTitle: null };
  if (!tenantId) return { payrollPositionId: null, jobTitle: name };
  const found = await db.payrollPosition.findFirst({
    where: { tenantId, name: { equals: name, mode: "insensitive" } },
    select: { id: true, name: true, active: true },
  });
  if (found) {
    if (!found.active) await db.payrollPosition.update({ where: { id: found.id }, data: { active: true } });
    return { payrollPositionId: found.id, jobTitle: found.name };
  }
  const created = await db.payrollPosition.create({ data: { tenantId, name }, select: { id: true, name: true } });
  return { payrollPositionId: created.id, jobTitle: created.name };
}
