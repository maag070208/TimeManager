import { randomUUID } from "node:crypto";
import type { GroupAgreementKind, PrismaClient } from "@prisma/client";
import { prismaClient } from "@core/config/database";
import { env } from "@core/config/env.config";
import { HttpError } from "@core/middlewares/error.middleware";
import { downloadObject, uploadObject } from "@core/services/storage";
import { requireTenantId } from "@core/tenancy";
import { DEFAULT_TIMEZONE, localDateKey } from "@core/utils/timezone";
import { tenantTimezone } from "@core/utils/tenant-timezone";
import type { AuditLogger } from "@modules/users/services/user.service";

const DOCUMENT_TYPES = new Set(["application/pdf", "image/jpeg", "image/png", "image/webp"]);
const dayOf = (key: string) => new Date(`${key}T00:00:00.000Z`);
const safeName = (name: string) => name.replace(/[^a-zA-Z0-9._-]/g, "_");

export interface GroupAgreementInput {
  kind: GroupAgreementKind;
  title: string;
  summary: string;
  reference?: string | null;
  distributesHours?: boolean;
  mealCountsAsWorked?: boolean;
  effectiveFrom: string;
  effectiveTo?: string | null;
  scheduleIds: string[];
}

const PUBLIC_FIELDS = {
  id: true,
  kind: true,
  title: true,
  summary: true,
  reference: true,
  distributesHours: true,
  mealCountsAsWorked: true,
  effectiveFrom: true,
  effectiveTo: true,
  documentName: true,
  createdAt: true,
  schedules: { select: { schedule: { select: { id: true, name: true } } } },
} as const;

const toDto = <T extends { documentName: string | null; schedules: Array<{ schedule: { id: string; name: string } }> }>({
  schedules,
  documentName,
  ...rest
}: T) => ({
  ...rest,
  schedules: schedules.map((row) => row.schedule),
  documentName,
  hasDocument: documentName !== null,
});

/**
 * Acuerdos de grupo: reglamento interior (arts. 422-425 LFT), contrato colectivo
 * (art. 386) o convenio con el sindicato, ligados a horarios. Son documentos de
 * la empresa: RH los registra con su acta y el personal de esos horarios los ve;
 * nadie los "acepta" por clic. El cálculo de la jornada los combina con los
 * convenios individuales y aplica lo más favorable (`loadDistributionTerms`).
 */
export class GroupAgreementService {
  constructor(
    private readonly db: PrismaClient = prismaClient,
    private readonly audit?: AuditLogger
  ) {}

  async list() {
    const rows = await this.db.groupWorkAgreement.findMany({
      select: { ...PUBLIC_FIELDS, createdBy: { select: { name: true } } },
      orderBy: { effectiveFrom: "desc" },
      take: 200,
    });
    return rows.map(toDto);
  }

  async create(actor: { id: string; name?: string | null }, input: GroupAgreementInput) {
    const scheduleIds = [...new Set(input.scheduleIds)];
    if (scheduleIds.length === 0) throw new HttpError(400, "GROUP_AGREEMENT_SCHEDULES_REQUIRED");
    const found = await this.db.schedule.count({ where: { id: { in: scheduleIds } } });
    if (found !== scheduleIds.length) throw new HttpError(404, "SCHEDULE_NOT_FOUND");
    const from = dayOf(input.effectiveFrom);
    const to = input.effectiveTo ? dayOf(input.effectiveTo) : null;
    if (to && to < from) throw new HttpError(400, "AGREEMENT_INVALID_RANGE");

    const tenantId = requireTenantId();
    const created = await this.db.groupWorkAgreement.create({
      data: {
        kind: input.kind,
        title: input.title.trim(),
        summary: input.summary.trim(),
        reference: input.reference?.trim() || null,
        distributesHours: input.distributesHours ?? false,
        mealCountsAsWorked: input.mealCountsAsWorked ?? false,
        effectiveFrom: from,
        effectiveTo: to,
        createdById: actor.id,
        schedules: { create: scheduleIds.map((scheduleId) => ({ scheduleId, tenantId })) },
      },
      select: PUBLIC_FIELDS,
    });
    await this.audit?.({
      action: "GROUP_AGREEMENT_CREATED",
      entityType: "GroupWorkAgreement",
      entityId: created.id,
      userId: actor.id,
      userName: actor.name ?? undefined,
      newState: {
        kind: created.kind,
        title: created.title,
        scheduleIds,
        distributesHours: created.distributesHours,
        mealCountsAsWorked: created.mealCountsAsWorked,
        effectiveFrom: input.effectiveFrom,
        effectiveTo: input.effectiveTo ?? null,
      },
    });
    return toDto(created);
  }

  /** Termina la vigencia (el acuerdo se conserva como evidencia de lo que aplicó). */
  async end(id: string, actor: { id: string; name?: string | null }, effectiveTo: string) {
    const agreement = await this.db.groupWorkAgreement.findUnique({ where: { id }, select: { effectiveFrom: true, effectiveTo: true } });
    if (!agreement) throw new HttpError(404, "AGREEMENT_NOT_FOUND");
    const to = dayOf(effectiveTo);
    if (to < agreement.effectiveFrom) throw new HttpError(400, "AGREEMENT_INVALID_RANGE");
    const updated = await this.db.groupWorkAgreement.update({ where: { id }, data: { effectiveTo: to }, select: PUBLIC_FIELDS });
    await this.audit?.({
      action: "GROUP_AGREEMENT_ENDED",
      entityType: "GroupWorkAgreement",
      entityId: id,
      userId: actor.id,
      userName: actor.name ?? undefined,
      previousState: { effectiveTo: agreement.effectiveTo?.toISOString().slice(0, 10) ?? null },
      newState: { effectiveTo },
    });
    return toDto(updated);
  }

  async attachDocument(id: string, actor: { id: string; name?: string | null }, file?: Express.Multer.File) {
    if (!file) throw new HttpError(400, "FILE_REQUIRED");
    if (!DOCUMENT_TYPES.has(file.mimetype)) throw new HttpError(400, "FILE_TYPE_IMAGE_OR_PDF");
    if (file.size > env.UPLOAD_MAX_BYTES) throw new HttpError(400, "FILE_TOO_LARGE");
    const exists = await this.db.groupWorkAgreement.findUnique({ where: { id }, select: { id: true } });
    if (!exists) throw new HttpError(404, "AGREEMENT_NOT_FOUND");
    const key = `nom/group-agreements/${id}/${randomUUID()}-${safeName(file.originalname)}`;
    await uploadObject(key, file.buffer, file.mimetype);
    const updated = await this.db.groupWorkAgreement.update({
      where: { id },
      data: { documentKey: key, documentName: file.originalname, documentType: file.mimetype },
      select: PUBLIC_FIELDS,
    });
    await this.audit?.({
      action: "GROUP_AGREEMENT_DOCUMENT_ATTACHED",
      entityType: "GroupWorkAgreement",
      entityId: id,
      userId: actor.id,
      userName: actor.name ?? undefined,
      newState: { documentName: file.originalname },
    });
    return toDto(updated);
  }

  /** Acta del acuerdo. Sin `forUserId` (RH) cualquiera del cliente; con él, solo si le aplica a esa persona. */
  async document(id: string, forUserId?: string) {
    if (forUserId && !(await this.mine(forUserId)).some((row) => row.id === id)) throw new HttpError(404, "AGREEMENT_NOT_FOUND");
    const agreement = await this.db.groupWorkAgreement.findUnique({
      where: { id },
      select: { documentKey: true, documentName: true, documentType: true },
    });
    if (!agreement?.documentKey) throw new HttpError(404, "FILE_NOT_FOUND");
    return {
      body: await downloadObject(agreement.documentKey),
      name: agreement.documentName ?? "acuerdo",
      type: agreement.documentType ?? "application/octet-stream",
    };
  }

  /** Acuerdos de grupo vigentes hoy para los horarios que tiene asignados la persona. */
  async mine(userId: string) {
    const today = dayOf(localDateKey(new Date(), (await tenantTimezone()) ?? DEFAULT_TIMEZONE));
    const assignments = await this.db.scheduleAssignment.findMany({
      where: { userId, validFrom: { lte: new Date() }, OR: [{ validTo: null }, { validTo: { gte: today } }] },
      select: { scheduleId: true },
    });
    const scheduleIds = [...new Set(assignments.map((row) => row.scheduleId))];
    if (scheduleIds.length === 0) return [];
    const rows = await this.db.groupWorkAgreement.findMany({
      where: {
        effectiveFrom: { lte: today },
        OR: [{ effectiveTo: null }, { effectiveTo: { gte: today } }],
        schedules: { some: { scheduleId: { in: scheduleIds } } },
      },
      select: PUBLIC_FIELDS,
      orderBy: { effectiveFrom: "desc" },
    });
    return rows.map(toDto);
  }
}
