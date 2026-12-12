import type { Prisma, PrismaClient } from "@prisma/client";

type Db = PrismaClient | Prisma.TransactionClient;

/**
 * Comida de la empresa cuando no se checa (`lunchPunchEnabled` apagado): no se
 * registra con checada, se da por hecha y todos los horarios descuentan la
 * comida fija de Configuración general (`defaultMealBreakMin`). LFT art. 63:
 * la jornada continua lleva al menos media hora de descanso; art. 64: si la
 * persona no puede salir, ese tiempo cuenta como trabajado (comida en 0).
 *
 * `null` si la empresa sí checa la comida: entonces cada horario define la suya.
 */
export const companyMealMinutes = async (db: Db, tenantId: string): Promise<number | null> => {
  const settings = await db.nomSettings.findUnique({
    where: { tenantId },
    select: { lunchPunchEnabled: true, defaultMealBreakMin: true },
  });
  if (!settings || settings.lunchPunchEnabled) return null;
  return settings.defaultMealBreakMin ?? 0;
};

/** Pone la comida fija de la empresa en todos sus horarios y quita las horas de comida por día. */
export const applyCompanyMeal = async (db: Db, minutes: number, scheduleId?: string): Promise<void> => {
  await db.schedule.updateMany({ where: scheduleId ? { id: scheduleId } : {}, data: { mealBreakMin: minutes } });
  await db.scheduleDay.updateMany({
    where: { ...(scheduleId ? { scheduleId } : {}), OR: [{ mealStartTime: { not: null } }, { mealEndTime: { not: null } }] },
    data: { mealStartTime: null, mealEndTime: null },
  });
};
