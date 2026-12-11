import { Prisma, type PrismaClient, type PunchAdjustmentStatus, type RemotePunchType } from "@prisma/client";
import { openLocation } from "./punch-location";
import { resequenceDay } from "./punch-sequence";
import { loadScheduleAssignments, scheduleOn } from "@modules/schedules/services/schedule-assignments";
import { lateMinutesOf, scheduledStartAt, shiftOf } from "@modules/schedules/services/workday-rules";
import { tenantCalendar } from "@core/utils/tenant-timezone";
import { applyApprovedAdjustments, loadApprovedAdjustments } from "@core/utils/adjusted-punches";
import { prismaClient } from "@core/config/database";
import { tenantTransaction } from "@core/tenancy";
import { HttpError } from "@core/middlewares/error.middleware";
import { localDayRange, localDateKey } from "@core/utils/timezone";
import type { AuditLogger } from "@modules/users/services/user.service";
import type { NotificationPort } from "@modules/notifications";
import type {
  AdjustmentCreateInput,
  AdjustmentDto,
  MyPunch,
  MyToday,
  PunchHistory,
  PunchSnapshot,
} from "../models/entity/nom.entity";

type Actor = { id: string; name?: string | null };

type AdjustmentRow = Prisma.PunchAdjustmentGetPayload<{
  include: {
    requestedBy: { select: { name: true } };
    decidedBy: { select: { name: true } };
  };
}>;

const adjustmentInclude = {
  requestedBy: { select: { name: true } },
  decidedBy: { select: { name: true } },
} as const;

const MISSING_PUNCH_NOTE = "Agregada por corrección aprobada (checada olvidada)";
const RESEQUENCE_REASON = "Reacomodo automático: se aprobó una checada olvidada y esta checada cambió de paso en el día";
/** Hasta cuántos días atrás se puede pedir una checada olvidada. */
export const MISSING_PUNCH_MAX_DAYS = 31;

const PUNCH_TYPE_LABEL: Record<string, string> = {
  ENTRY: "la entrada",
  EXIT: "la salida",
  LUNCH_START: "la salida a comer",
  LUNCH_END: "el regreso de comer",
};

const ENTITY_OF_TARGET = {
  CLOCK: "TimeClockPunch",
  REMOTE: "RemotePunch",
  ACCESS: "AccessEvent",
  MISSING: "User",
} as const;

/**
 * Correcciones de checadas (F2-01/F2-02).
 *
 * La checada NUNCA se edita ni se borra (trigger append-only en la BD): cada
 * corrección es un `PunchAdjustment` con quién/cuándo/por qué, snapshot del
 * valor anterior, valor propuesto y aprobador. El valor vigente se calcula al
 * vuelo aplicando los ajustes APROBADOS, y cada paso queda en `audit_logs`.
 */
export class PunchAdjustmentsService {
  constructor(
    private readonly db: PrismaClient = prismaClient,
    private readonly audit?: AuditLogger,
    private readonly notifications?: NotificationPort
  ) {}

  private async whenLabel(iso: unknown, tenantId: string | null): Promise<string | null> {
    if (typeof iso !== "string") return null;
    const timeZone = await this.timezoneOf(tenantId);
    return new Date(iso).toLocaleString("es-MX", { dateStyle: "medium", timeStyle: "short", timeZone });
  }

  /** Qué pidió la persona, en palabras: «olvidó checar la salida» o «la hora de una checada». */
  private whatLabel(targetType: string, newState: unknown): string {
    const type = (newState as { type?: string } | null)?.type;
    return targetType === "MISSING" ? `olvidó checar ${PUNCH_TYPE_LABEL[type ?? ""] ?? "una checada"}` : "la hora de una checada";
  }

  /** Aviso a RH y administración del cliente: alguien pidió corregir una checada. */
  private async notifyRequested(row: { requestedById: string; targetType: string; newState: unknown; reason: string }, name: string, tenantId: string | null) {
    const when = await this.whenLabel((row.newState as { occurredAt?: unknown } | null)?.occurredAt, tenantId);
    const title = row.targetType === "MISSING" ? `${name} ${this.whatLabel(row.targetType, row.newState)}` : `${name} pidió corregir la hora de una checada`;
    await this.notifications
      ?.notifyAdminHr({ actorId: row.requestedById, type: "PUNCH_CORRECTION_REQUESTED", title, detail: [when, row.reason].filter(Boolean).join(" · ") })
      .catch(() => undefined);
  }

  private async loadTarget(targetId: string) {
    const clock = await this.db.timeClockPunch.findUnique({ where: { id: targetId } });
    if (clock) return { kind: "CLOCK" as const, punch: clock };
    const remote = await this.db.remotePunch.findUnique({
      where: { id: targetId },
      include: { user: { select: { id: true, name: true, employeeNumber: true } } },
    });
    if (remote) return { kind: "REMOTE" as const, punch: remote };
    throw new HttpError(404, "PUNCH_NOT_FOUND");
  }

  private snapshotOf(target: Awaited<ReturnType<PunchAdjustmentsService["loadTarget"]>>): PunchSnapshot {
    if (target.kind === "REMOTE") {
      const remote = target.punch;
      return {
        occurredAt: remote.occurredAt.toISOString(),
        method: remote.workMode as PunchSnapshot["method"],
        minor: 0,
        clockSerial: "REMOTO",
        serialNo: 0,
        employeeNumber: remote.user.employeeNumber ?? "",
        name: remote.user.name,
      };
    }
    const clock = target.punch;
    return {
      occurredAt: clock.occurredAt.toISOString(),
      method: clock.method as PunchSnapshot["method"],
      minor: clock.minor,
      clockSerial: clock.clockSerial,
      serialNo: clock.serialNo,
      employeeNumber: clock.employeeNumber,
      name: clock.name,
    };
  }

  private toDto(row: AdjustmentRow): AdjustmentDto {
    return {
      id: row.id,
      targetType: row.targetType,
      punchId: row.targetType === "MISSING" ? row.remotePunchId : (row.punchId ?? row.targetId),
      status: row.status,
      reason: row.reason,
      previousState: row.previousState as Record<string, unknown>,
      newState: row.newState as Record<string, unknown>,
      requestedById: row.requestedById,
      requestedByName: row.requestedBy?.name ?? null,
      createdAt: row.createdAt.toISOString(),
      decidedById: row.decidedById ?? null,
      decidedByName: row.decidedBy?.name ?? null,
      decidedAt: row.decidedAt?.toISOString() ?? null,
      decisionNote: row.decisionNote ?? null,
    };
  }

  async create(
    punchId: string,
    input: AdjustmentCreateInput,
    actor: Actor,
    source: "HR" | "EMPLOYEE" = "HR"
  ): Promise<AdjustmentDto> {
    const target = await this.loadTarget(punchId);

    const newState: Record<string, unknown> = {};
    if (input.occurredAt !== undefined) {
      const occurredAt = new Date(input.occurredAt);
      if (Number.isNaN(occurredAt.getTime())) throw new HttpError(400, "INVALID_ADJUSTMENT_DATE");
      newState.occurredAt = occurredAt.toISOString();
    }
    if (target.kind === "CLOCK") {
      if (input.method !== undefined) newState.method = input.method;
      if (input.minor !== undefined) newState.minor = input.minor;
    } else {
      if (input.punchType !== undefined) newState.type = input.punchType;
      if (input.workMode !== undefined) newState.workMode = input.workMode;
    }
    if (input.note !== undefined) newState.note = input.note;
    if (Object.keys(newState).length === 0) {
      throw new HttpError(400, "PUNCH_ADJUSTMENT_NO_CHANGES");
    }

    const previousState = this.snapshotOf(target);
    const row = await this.db.punchAdjustment.create({
      data: {
        targetType: target.kind,
        targetId: punchId,
        punchId: target.kind === "CLOCK" ? punchId : null,
        remotePunchId: target.kind === "REMOTE" ? punchId : null,
        requestedById: actor.id,
        reason: input.reason,
        previousState: previousState as unknown as Record<string, any>,
        newState: newState as unknown as Record<string, any>,
      },
      include: adjustmentInclude,
    });

    await this.audit?.({
      action: source === "EMPLOYEE" ? "PUNCH_DISCREPANCY_REPORTED" : "PUNCH_ADJUSTMENT_REQUESTED",
      entityType: target.kind === "CLOCK" ? "TimeClockPunch" : "RemotePunch",
      entityId: punchId,
      userId: actor.id,
      userName: actor.name ?? undefined,
      previousState: previousState as unknown as Record<string, any>,
      newState: newState as unknown as Record<string, any>,
      metadata: { adjustmentId: row.id, reason: input.reason, source },
    });
    if (source === "EMPLOYEE") await this.notifyRequested(row, actor.name ?? "Alguien del personal", row.tenantId ?? null);

    return this.toDto(row);
  }

  private async auditTrail(entityType: string, punchId: string, adjustmentIds: string[]) {
    const audit = await this.db.auditLog.findMany({
      where: {
        OR: [
          { entityType, entityId: punchId },
          { entityType: "PunchAdjustment", entityId: { in: adjustmentIds } },
        ],
      },
      orderBy: { createdAt: "asc" },
    });
    return audit.map((entry) => ({
      id: entry.id,
      action: entry.action,
      entityType: entry.entityType,
      entityId: entry.entityId,
      userId: entry.userId,
      userName: entry.userName,
      previousState: (entry.previousState as Record<string, unknown> | null) ?? null,
      newState: (entry.newState as Record<string, unknown> | null) ?? null,
      metadata: (entry.metadata as Record<string, unknown> | null) ?? null,
      createdAt: entry.createdAt.toISOString(),
    }));
  }

  /** Historial visible de una checada: ajustes + pista de auditoría. */
  async history(punchId: string): Promise<PunchHistory> {
    const target = await this.loadTarget(punchId);
    if (target.kind === "REMOTE") {
      const adjustments = await this.db.punchAdjustment.findMany({
        where: { targetType: "REMOTE", targetId: punchId },
        orderBy: { createdAt: "asc" },
        include: adjustmentInclude,
      });
      const effective = { occurredAt: target.punch.occurredAt.toISOString(), type: target.punch.type };
      const appliedAdjustmentIds: string[] = [];
      for (const adjustment of adjustments) {
        if (adjustment.status !== "APPROVED") continue;
        const state = adjustment.newState as Record<string, unknown>;
        if (typeof state.occurredAt === "string") effective.occurredAt = state.occurredAt;
        if (typeof state.type === "string") effective.type = state.type as typeof effective.type;
        appliedAdjustmentIds.push(adjustment.id);
      }
      return {
        punch: {
          id: target.punch.id,
          clockSerial: "REMOTO",
          serialNo: 0,
          employeeNumber: target.punch.user.employeeNumber ?? "",
          name: target.punch.user.name,
          method: target.punch.workMode as PunchHistory["punch"]["method"],
          minor: 0,
          occurredAt: target.punch.occurredAt.toISOString(),
          createdAt: target.punch.createdAt.toISOString(),
        },
        effective: {
          occurredAt: effective.occurredAt,
          method: target.punch.workMode as PunchHistory["effective"]["method"],
          minor: 0,
          appliedAdjustmentIds,
        },
        adjustments: adjustments.map((a) => this.toDto(a)),
        audit: await this.auditTrail("RemotePunch", punchId, adjustments.map((a) => a.id)),
      } as unknown as PunchHistory;
    }
    const punch = target.punch;
    const adjustments = await this.db.punchAdjustment.findMany({
      where: { targetType: "CLOCK", targetId: punchId },
      orderBy: { createdAt: "asc" },
      include: adjustmentInclude,
    });


    // Valor vigente: se aplican solo los ajustes aprobados, en orden de captura.
    const effective = {
      occurredAt: punch.occurredAt.toISOString(),
      method: punch.method as string,
      minor: punch.minor,
    };
    const appliedAdjustmentIds: string[] = [];
    for (const adjustment of adjustments) {
      if (adjustment.status !== "APPROVED") continue;
      const state = adjustment.newState as Record<string, unknown>;
      if (typeof state.occurredAt === "string") effective.occurredAt = state.occurredAt;
      if (typeof state.method === "string") effective.method = state.method;
      if (typeof state.minor === "number") effective.minor = state.minor;
      appliedAdjustmentIds.push(adjustment.id);
    }

    return {
      punch: {
        id: punch.id,
        clockSerial: punch.clockSerial,
        serialNo: punch.serialNo,
        employeeNumber: punch.employeeNumber,
        name: punch.name,
        method: punch.method,
        minor: punch.minor,
        occurredAt: punch.occurredAt.toISOString(),
        createdAt: punch.createdAt.toISOString(),
      },
      effective: {
        occurredAt: effective.occurredAt,
        method: effective.method as PunchHistory["effective"]["method"],
        minor: effective.minor,
        appliedAdjustmentIds,
      },
      adjustments: adjustments.map((a) => this.toDto(a)),
      audit: await this.auditTrail("TimeClockPunch", punchId, adjustments.map((a) => a.id)),
    };
  }

  async list(params: {
    status?: PunchAdjustmentStatus;
    limit?: number;
  }): Promise<AdjustmentDto[]> {
    const rows = await this.db.punchAdjustment.findMany({
      where: params.status ? { status: params.status } : undefined,
      orderBy: { createdAt: "desc" },
      take: params.limit ?? 100,
      include: adjustmentInclude,
    });
    return rows.map((row) => this.toDto(row));
  }

  /** Aprobar/rechazar. Un usuario no puede decidir su propio ajuste. */
  async decide(
    adjustmentId: string,
    decision: "APPROVE" | "REJECT",
    note: string | undefined,
    actor: Actor
  ): Promise<AdjustmentDto> {
    const adjustment = await this.db.punchAdjustment.findUnique({ where: { id: adjustmentId } });
    if (!adjustment) throw new HttpError(404, "PUNCH_ADJUSTMENT_NOT_FOUND");
    if (adjustment.status !== "PENDING") throw new HttpError(409, "PUNCH_ADJUSTMENT_NOT_PENDING");
    if (adjustment.requestedById === actor.id) {
      throw new HttpError(403, "SELF_APPROVAL_FORBIDDEN");
    }

    const status = decision === "APPROVE" ? "APPROVED" : "REJECTED";
    const decidedAt = new Date();
    // Checada olvidada aprobada: el marcaje se inserta en la misma transacción
    // que la decisión, con id de idempotencia derivado del ajuste.
    const outcome = await tenantTransaction(this.db, async (tx) => {
      const result = await tx.punchAdjustment.updateMany({
        where: { id: adjustmentId, status: "PENDING" },
        data: { status, decidedById: actor.id, decidedAt, decisionNote: note ?? null },
      });
      if (result.count === 0) throw new HttpError(409, "PUNCH_ADJUSTMENT_ALREADY_DECIDED");
      if (decision !== "APPROVE" || adjustment.targetType !== "MISSING") return null;

      const state = adjustment.newState as { type?: RemotePunchType; occurredAt?: string };
      if (!state.type || !state.occurredAt) throw new HttpError(422, "MISSING_PUNCH_INVALID");
      const registration = await tx.teleworkRegistration.findFirst({
        where: { userId: adjustment.targetId, status: "ACTIVE" },
        select: { mode: true },
      });
      const punch = await tx.remotePunch.create({
        data: {
          userId: adjustment.targetId,
          type: state.type,
          workMode: registration?.mode ?? undefined,
          occurredAt: new Date(state.occurredAt),
          note: MISSING_PUNCH_NOTE,
          clientEventId: `adjustment:${adjustmentId}`,
        },
      });
      await tx.punchAdjustment.update({ where: { id: adjustmentId }, data: { remotePunchId: punch.id } });
      const resequenced = await this.resequenceAfterMissing(tx as unknown as PrismaClient, punch, actor);
      return { punch, resequenced };
    });

    const row = await this.db.punchAdjustment.findUniqueOrThrow({
      where: { id: adjustmentId },
      include: adjustmentInclude,
    });

    const created = outcome?.punch ?? null;
    if (created) {
      await this.audit?.({
        action: "REMOTE_PUNCH_RECORDED",
        entityType: "RemotePunch",
        entityId: created.id,
        userId: actor.id,
        userName: actor.name ?? undefined,
        newState: { type: created.type, workMode: created.workMode, occurredAt: created.occurredAt.toISOString() },
        metadata: { employeeId: created.userId, adjustmentId, origin: "MISSING_PUNCH_APPROVED" },
      });
      for (const change of outcome?.resequenced ?? []) {
        await this.audit?.({
          action: "PUNCH_ADJUSTMENT_APPROVED",
          entityType: "RemotePunch",
          entityId: change.id,
          userId: actor.id,
          userName: actor.name ?? undefined,
          previousState: { type: change.from },
          newState: { type: change.to, adjustmentId: change.adjustmentId },
          metadata: { employeeId: created.userId, sourceAdjustmentId: adjustmentId, origin: "MISSING_PUNCH_RESEQUENCE" },
        });
      }
    }

    await this.audit?.({
      action: decision === "APPROVE" ? "PUNCH_ADJUSTMENT_APPROVED" : "PUNCH_ADJUSTMENT_REJECTED",
      entityType: ENTITY_OF_TARGET[adjustment.targetType],
      entityId: adjustment.targetId,
      userId: actor.id,
      userName: actor.name ?? undefined,
      previousState: { status: "PENDING" },
      newState: { status, decisionNote: note ?? null, adjustmentId },
      metadata: { adjustmentId, reason: adjustment.reason },
    });

    const approved = decision === "APPROVE";
    const when = await this.whenLabel((adjustment.newState as { occurredAt?: unknown } | null)?.occurredAt, adjustment.tenantId ?? null);
    await this.notifications
      ?.createNotification({
        userId: adjustment.requestedById,
        tenantId: adjustment.tenantId ?? undefined,
        type: approved ? "PUNCH_CORRECTION_APPROVED" : "PUNCH_CORRECTION_REJECTED",
        title: `${approved ? "Aprobaron" : "Rechazaron"} tu corrección: ${this.whatLabel(adjustment.targetType, adjustment.newState)}`,
        detail: [when, note].filter(Boolean).join(" · ") || undefined,
      })
      .catch(() => undefined);

    return this.toDto(row);
  }

  /**
   * Tras agregar una checada olvidada, el resto del día se reacomoda: la que ya
   * no encaja (p. ej. una «entrada» de la tarde que en realidad fue la salida)
   * recibe un ajuste aprobado con su nuevo tipo. La checada original no cambia.
   */
  private async resequenceAfterMissing(
    tx: PrismaClient,
    punch: { id: string; userId: string; occurredAt: Date },
    actor: Actor
  ): Promise<Array<{ id: string; from: RemotePunchType; to: RemotePunchType; adjustmentId: string }>> {
    const user = await tx.user.findUnique({ where: { id: punch.userId }, select: { tenantId: true } });
    const [timezone, settings] = await Promise.all([
      this.timezoneOf(user?.tenantId ?? null),
      user?.tenantId ? tx.nomSettings.findUnique({ where: { tenantId: user.tenantId }, select: { lunchPunchEnabled: true } }) : null,
    ]);
    const { start, end } = localDayRange(localDateKey(punch.occurredAt, timezone), timezone);
    const raw = await tx.remotePunch.findMany({
      where: { userId: punch.userId, occurredAt: { gte: start, lt: end } },
      select: { id: true, type: true, occurredAt: true },
    });
    const fixes = await loadApprovedAdjustments(tx, raw.map((row) => row.id), "REMOTE");
    const day = applyApprovedAdjustments(raw, fixes).map((row) => ({ id: row.id, type: row.type as RemotePunchType, at: row.occurredAt }));
    const changes = resequenceDay(day, punch.id, settings?.lunchPunchEnabled ?? true);
    const decidedAt = new Date();
    const applied: Array<{ id: string; from: RemotePunchType; to: RemotePunchType; adjustmentId: string }> = [];
    for (const change of changes) {
      const occurredAt = day.find((row) => row.id === change.id)!.at.toISOString();
      const row = await tx.punchAdjustment.create({
        data: {
          targetType: "REMOTE",
          targetId: change.id,
          remotePunchId: change.id,
          requestedById: actor.id,
          reason: RESEQUENCE_REASON,
          previousState: { type: change.from, occurredAt },
          newState: { type: change.to, occurredAt },
          status: "APPROVED",
          decidedById: actor.id,
          decidedAt,
        },
      });
      applied.push({ ...change, adjustmentId: row.id });
    }
    return applied;
  }

  // ── Flujo del trabajador (consulta de sus marcajes y discrepancias) ──────

  private async employeeNumbersOf(userId: string): Promise<{ numbers: string[]; user: { id: string; name: string; employeeNumber: string | null; tenantId: string | null } }> {
    const [user, links] = await Promise.all([
      this.db.user.findUnique({
        where: { id: userId },
        select: { id: true, name: true, employeeNumber: true, tenantId: true },
      }),
      this.db.timeClockEmployee.findMany({
        where: { userId },
        select: { employeeNumber: true },
      }),
    ]);
    if (!user) throw new HttpError(404, "USER_NOT_FOUND");
    const numbers = [
      ...(user.employeeNumber ? [user.employeeNumber] : []),
      ...links.map((link) => link.employeeNumber),
    ];
    return { numbers: [...new Set(numbers)], user };
  }

  private async timezoneOf(tenantId: string | null): Promise<string> {
    if (!tenantId) return "America/Mexico_City";
    return (await tenantCalendar(tenantId, this.db as never)).timezone ?? "America/Mexico_City";
  }

  /** Marcajes propios del trabajador (reloj + eventos de acceso). */
  /** El día de hoy de la persona contra su horario: retardo con la misma regla que Asistencias. */
  async myToday(userId: string, now: Date = new Date()): Promise<MyToday> {
    const { user } = await this.employeeNumbersOf(userId);
    const timezone = await this.timezoneOf(user.tenantId);
    const date = localDateKey(now, timezone);
    const [punches, assignments] = await Promise.all([
      this.myPunches(userId, { from: date, to: date }),
      loadScheduleAssignments(this.db, [userId], localDayRange(date, timezone)),
    ]);
    const schedule = scheduleOn(assignments, userId, date);
    const entry = punches
      .filter((punch) => punch.type === "ENTRY" || punch.type === null)
      .map((punch) => punch.occurredAt)
      .sort()[0] ?? null;
    return {
      date,
      schedule: schedule ? { name: schedule.name, shift: shiftOf(schedule, date), entryToleranceMin: schedule.entryToleranceMin } : null,
      restDay: !!schedule && scheduledStartAt(schedule, date, timezone) === null,
      entryAt: entry,
      lateMinutes: entry ? lateMinutesOf(schedule, date, timezone, new Date(entry)) : 0,
    };
  }

  async myPunches(
    userId: string,
    params: { from?: string; to?: string; limit?: number }
  ): Promise<MyPunch[]> {
    const { numbers, user } = await this.employeeNumbersOf(userId);
    const timezone = await this.timezoneOf(user.tenantId);
    const today = localDateKey(new Date(), timezone);
    const fromKey = params.from ?? today;
    const toKey = params.to ?? today;
    const from = localDayRange(fromKey, timezone).start;
    const to = localDayRange(toKey, timezone).end;
    const limit = params.limit ?? 200;

    const [rawPunches, events, rawRemote] = await Promise.all([
      numbers.length
        ? this.db.timeClockPunch.findMany({
            where: { employeeNumber: { in: numbers }, occurredAt: { gte: from, lt: to } },
            orderBy: { occurredAt: "desc" },
            take: limit,
            select: {
              id: true,
              occurredAt: true,
              method: true,
              clockSerial: true,
            },
          })
        : Promise.resolve([]),
      this.db.accessEvent.findMany({
        where: { employeeId: userId, occurredAt: { gte: from, lt: to } },
        orderBy: { occurredAt: "desc" },
        take: limit,
        select: { id: true, occurredAt: true, method: true, type: true },
      }),
      this.db.remotePunch.findMany({
        where: { userId, occurredAt: { gte: from, lt: to } },
        orderBy: { occurredAt: "desc" },
        take: limit,
        select: { id: true, occurredAt: true, type: true, source: true, workMode: true, latitude: true, longitude: true, location: true },
      }),
    ]);

    // El trabajador ve la hora vigente: la original más las correcciones aprobadas.
    const [clockFixes, remoteFixes] = await Promise.all([
      loadApprovedAdjustments(this.db, rawPunches.map((p) => p.id), "CLOCK"),
      loadApprovedAdjustments(this.db, rawRemote.map((p) => p.id), "REMOTE"),
    ]);
    const punches = applyApprovedAdjustments(rawPunches, clockFixes);
    const remotePunches = applyApprovedAdjustments(rawRemote, remoteFixes);

    const merged: MyPunch[] = [
      ...punches.map((punch) => ({
        id: punch.id,
        source: "CLOCK" as const,
        channel: "CLOCK" as const,
        type: null,
        occurredAt: punch.occurredAt.toISOString(),
        method: punch.method,
        clockSerial: punch.clockSerial,
      })),
      ...events.map((event) => ({
        id: event.id,
        source: "ACCESS" as const,
        channel: null,
        type: event.type,
        occurredAt: event.occurredAt.toISOString(),
        method: event.method,
        clockSerial: null,
      })),
      ...remotePunches.map((punch) => ({
        id: punch.id,
        source: "REMOTE" as const,
        // Canal real del marcaje remoto (web o app móvil).
        channel: punch.source,
        type: punch.type,
        occurredAt: punch.occurredAt.toISOString(),
        method: punch.workMode,
        clockSerial: null,
        latitude: openLocation(punch)?.latitude ?? null,
        longitude: openLocation(punch)?.longitude ?? null,
      })),
    ];
    merged.sort((a, b) => b.occurredAt.localeCompare(a.occurredAt));
    return merged.slice(0, limit);
  }

  /** El trabajador reporta una discrepancia sobre una checada propia. */
  async reportDiscrepancy(
    userId: string,
    input: { punchId: string; reason: string; expectedOccurredAt?: string }
  ): Promise<AdjustmentDto> {
    const { numbers, user } = await this.employeeNumbersOf(userId);
    const target = await this.loadTarget(input.punchId);
    if (target.kind === "REMOTE") {
      if (target.punch.userId !== userId) throw new HttpError(403, "NOT_YOUR_PUNCH");
    } else if (!numbers.includes(target.punch.employeeNumber)) {
      throw new HttpError(403, "NOT_YOUR_PUNCH");
    }
    return this.create(
      input.punchId,
      {
        reason: input.reason,
        occurredAt: input.expectedOccurredAt,
        note: "Discrepancia reportada por el trabajador",
      },
      { id: user.id, name: user.name },
      "EMPLOYEE"
    );
  }

  /**
   * El trabajador pide una checada que nunca se registró. Queda pendiente para
   * RH; al aprobarse se crea el marcaje (ver `decide`).
   */
  async reportMissingPunch(
    userId: string,
    input: { type: RemotePunchType; occurredAt: string; reason: string },
    now: Date = new Date()
  ): Promise<AdjustmentDto> {
    const { user } = await this.employeeNumbersOf(userId);
    const occurredAt = new Date(input.occurredAt);
    if (Number.isNaN(occurredAt.getTime())) throw new HttpError(400, "INVALID_ADJUSTMENT_DATE");
    const oldest = now.getTime() - MISSING_PUNCH_MAX_DAYS * 24 * 60 * 60 * 1000;
    if (occurredAt.getTime() > now.getTime() || occurredAt.getTime() < oldest) {
      throw new HttpError(400, "MISSING_PUNCH_OUT_OF_RANGE");
    }

    const timezone = await this.timezoneOf(user.tenantId);
    const day = localDateKey(occurredAt, timezone);
    const pending = await this.db.punchAdjustment.findMany({
      where: { targetType: "MISSING", targetId: userId, status: "PENDING" },
      select: { newState: true },
    });
    const duplicated = pending.some(({ newState }) => {
      const state = newState as { type?: string; occurredAt?: string };
      return state.type === input.type && typeof state.occurredAt === "string" && localDateKey(new Date(state.occurredAt), timezone) === day;
    });
    if (duplicated) throw new HttpError(409, "MISSING_PUNCH_ALREADY_REQUESTED");

    const previousState = { missing: true, employeeNumber: user.employeeNumber ?? "", name: user.name };
    const newState = { type: input.type, occurredAt: occurredAt.toISOString() };
    const row = await this.db.punchAdjustment.create({
      data: {
        targetType: "MISSING",
        targetId: userId,
        requestedById: userId,
        reason: input.reason,
        previousState,
        newState,
      },
      include: adjustmentInclude,
    });

    await this.audit?.({
      action: "MISSING_PUNCH_REQUESTED",
      entityType: "User",
      entityId: userId,
      userId,
      userName: user.name,
      previousState,
      newState,
      metadata: { adjustmentId: row.id, reason: input.reason, source: "EMPLOYEE" },
    });
    await this.notifyRequested(row, user.name, user.tenantId);

    return this.toDto(row);
  }

  /** Discrepancias/reportes del propio trabajador con su estado. */
  async myDiscrepancies(userId: string): Promise<AdjustmentDto[]> {
    const rows = await this.db.punchAdjustment.findMany({
      where: { requestedById: userId },
      orderBy: { createdAt: "desc" },
      take: 100,
      include: adjustmentInclude,
    });
    return rows.map((row) => this.toDto(row));
  }
}
