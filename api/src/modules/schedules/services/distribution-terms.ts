import type { Prisma, PrismaClient } from "@prisma/client";

type Db = PrismaClient | Prisma.TransactionClient;

/**
 * Lo que los acuerdos vigentes cambian en el cálculo de la jornada de una
 * persona. Junta su convenio individual aceptado (art. 59) y los acuerdos de
 * grupo de sus horarios (reglamento interior, contrato colectivo); lo
 * individual puede mejorar lo del grupo pero no quitarle nada (arts. 394 y
 * 396), así que cada condición aplica si cualquiera de los dos la da.
 */
export interface DistributionTerms {
  /** Las horas de la semana se reparten: los días largos del horario son jornada, no extra. */
  distributesHours: boolean;
  /** Art. 64 LFT: no puede salir a comer, su comida cuenta como trabajada. */
  mealCountsAsWorked: boolean;
}

/** Acuerdos individuales aceptados y de grupo vigentes en el rango, por persona (solo quien tiene alguno). */
export const loadDistributionTerms = async (
  db: Db,
  userIds: string[],
  range: { start: Date; end: Date }
): Promise<Map<string, DistributionTerms>> => {
  const terms = new Map<string, DistributionTerms>();
  if (userIds.length === 0) return terms;
  const add = (userId: string, next: DistributionTerms) => {
    const current = terms.get(userId);
    terms.set(userId, {
      distributesHours: (current?.distributesHours ?? false) || next.distributesHours,
      mealCountsAsWorked: (current?.mealCountsAsWorked ?? false) || next.mealCountsAsWorked,
    });
  };
  const effective = {
    effectiveFrom: { lte: range.end },
    OR: [{ effectiveTo: null }, { effectiveTo: { gte: range.start } }],
  };

  const [individual, assignments] = await Promise.all([
    db.workdayDistributionAgreement.findMany({
      where: { userId: { in: userIds }, acceptedAt: { not: null }, ...effective },
      select: { userId: true, mealCountsAsWorked: true },
    }),
    db.scheduleAssignment.findMany({
      where: { userId: { in: userIds }, validFrom: { lte: range.end }, OR: [{ validTo: null }, { validTo: { gte: range.start } }] },
      select: { userId: true, scheduleId: true },
    }),
  ]);
  for (const row of individual) {
    if (row.userId) add(row.userId, { distributesHours: true, mealCountsAsWorked: row.mealCountsAsWorked });
  }

  const scheduleIds = [...new Set(assignments.map((row) => row.scheduleId))];
  if (scheduleIds.length === 0) return terms;
  const groups = await db.groupWorkAgreement.findMany({
    where: {
      effectiveFrom: effective.effectiveFrom,
      AND: [{ OR: effective.OR }, { OR: [{ distributesHours: true }, { mealCountsAsWorked: true }] }],
      schedules: { some: { scheduleId: { in: scheduleIds } } },
    },
    select: { distributesHours: true, mealCountsAsWorked: true, schedules: { select: { scheduleId: true } } },
  });
  for (const group of groups) {
    const covered = new Set(group.schedules.map((row) => row.scheduleId));
    for (const assignment of assignments) {
      if (covered.has(assignment.scheduleId)) add(assignment.userId, group);
    }
  }
  return terms;
};
