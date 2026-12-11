import type { PrismaClient } from "@prisma/client";

export interface ApprovedAdjustment {
  punchId: string;
  newState: unknown;
  decidedAt: Date | null;
  createdAt: Date;
}

/**
 * Correcciones aprobadas que aplican sobre una checada. La checada original
 * nunca se modifica (append-only): el valor vigente se materializa al vuelo.
 */
export const loadApprovedAdjustments = async (
  db: PrismaClient,
  punchIds: string[],
  targetType: "CLOCK" | "REMOTE" = "CLOCK"
): Promise<ApprovedAdjustment[]> => {
  if (punchIds.length === 0) return [];
  const rows = await db.punchAdjustment.findMany({
    where: { targetType, targetId: { in: punchIds }, status: "APPROVED" },
    orderBy: [{ decidedAt: "asc" }, { createdAt: "asc" }],
    select: { targetId: true, newState: true, decidedAt: true, createdAt: true },
  });
  return rows.map((row) => ({
    punchId: row.targetId,
    newState: row.newState,
    decidedAt: row.decidedAt,
    createdAt: row.createdAt,
  }));
};

/** Aplica en orden los ajustes aprobados y devuelve las checadas con su hora (y tipo, si lo tienen) vigentes. */
export const applyApprovedAdjustments = <T extends { id: string; occurredAt: Date; type?: unknown }>(
  punches: T[],
  adjustments: ApprovedAdjustment[]
): T[] => {
  if (adjustments.length === 0) return punches;
  const byPunch = new Map<string, ApprovedAdjustment[]>();
  for (const adjustment of adjustments) {
    const list = byPunch.get(adjustment.punchId) ?? [];
    list.push(adjustment);
    byPunch.set(adjustment.punchId, list);
  }
  return punches.map((punch) => {
    const list = byPunch.get(punch.id);
    if (!list) return punch;
    let occurredAt = punch.occurredAt;
    let type = punch.type;
    for (const adjustment of list) {
      const state = adjustment.newState as Record<string, unknown> | null;
      if (typeof state?.occurredAt === "string") {
        const next = new Date(state.occurredAt);
        if (!Number.isNaN(next.getTime())) occurredAt = next;
      }
      if (typeof state?.type === "string" && "type" in punch) type = state.type;
    }
    return occurredAt.getTime() === punch.occurredAt.getTime() && type === punch.type ? punch : { ...punch, occurredAt, type };
  });
};
