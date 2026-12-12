import type { Prisma, PrismaClient } from "@prisma/client";

type Db = PrismaClient | Prisma.TransactionClient;

/** Lo que el convenio de distribución aceptado y vigente cambia en el cálculo de la jornada de una persona. */
export interface DistributionTerms {
  /** Art. 64 LFT: no puede salir a comer, su comida cuenta como trabajada. */
  mealCountsAsWorked: boolean;
}

/** Convenios de distribución aceptados y vigentes en el rango, por persona. */
export const loadDistributionTerms = async (
  db: Db,
  userIds: string[],
  range: { start: Date; end: Date }
): Promise<Map<string, DistributionTerms>> => {
  if (userIds.length === 0) return new Map();
  const rows = await db.workdayDistributionAgreement.findMany({
    where: {
      userId: { in: userIds },
      acceptedAt: { not: null },
      effectiveFrom: { lte: range.end },
      OR: [{ effectiveTo: null }, { effectiveTo: { gte: range.start } }],
    },
    select: { userId: true, mealCountsAsWorked: true },
  });
  const terms = new Map<string, DistributionTerms>();
  for (const row of rows) {
    if (!row.userId) continue;
    const current = terms.get(row.userId);
    terms.set(row.userId, { mealCountsAsWorked: (current?.mealCountsAsWorked ?? false) || row.mealCountsAsWorked });
  }
  return terms;
};
