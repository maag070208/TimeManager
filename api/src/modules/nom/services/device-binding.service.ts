import { Prisma, type PrismaClient, type RemotePunchSource, type UserDevice } from "@prisma/client";
import { prismaClient } from "@core/config/database";
import { HttpError } from "@core/middlewares/error.middleware";
import { tenantTransaction } from "@core/tenancy";
import type { AuditLogger } from "@modules/users/services/user.service";
import type { DeviceRegisterInput } from "../models/entity/nom.entity";
import { parseDevicePublicKey, punchSigningPayload, verifyPunchSignature } from "./device-signature";

type Actor = { id: string; name?: string | null };
type Tx = Prisma.TransactionClient;

export type UserDeviceDto = {
  id: string;
  status: UserDevice["status"];
  platform: string;
  model: string | null;
  biometric: boolean;
  createdAt: string;
  decidedAt: string | null;
  lastUsedAt: string | null;
};

const toDto = (d: UserDevice): UserDeviceDto => ({
  id: d.id,
  status: d.status,
  platform: d.platform,
  model: d.model,
  biometric: d.biometric,
  createdAt: d.createdAt.toISOString(),
  decidedAt: d.decidedAt?.toISOString() ?? null,
  lastUsedAt: d.lastUsedAt?.toISOString() ?? null,
});

const isUniqueViolation = (error: unknown) =>
  error instanceof Prisma.PrismaClientKnownRequestError && error.code === "P2002";

/**
 * Teléfono de cada persona para checar desde la app.
 *
 * - Un teléfono (`hardwareId`) está activo para una sola persona del cliente y
 *   cada persona tiene un solo teléfono activo (índices únicos parciales).
 * - El primer teléfono de una persona queda activo solo. Uno nuevo reemplaza al
 *   anterior, salvo que la persona tenga «exigir teléfono registrado»: entonces
 *   queda pendiente hasta que RH lo apruebe.
 * - Con «exigir teléfono registrado», cada checada debe venir firmada por la
 *   llave biométrica del teléfono activo y la checada web se bloquea.
 */
export class DeviceBindingService {
  constructor(
    private readonly db: PrismaClient = prismaClient,
    private readonly audit?: AuditLogger
  ) {}

  async register(userId: string, input: DeviceRegisterInput, actor: Actor) {
    if (!parseDevicePublicKey(input.publicKey)) throw new HttpError(400, "DEVICE_KEY_INVALID");
    const user = await this.db.user.findUnique({
      where: { id: userId },
      select: { tenantId: true, requireRegisteredDevice: true },
    });
    if (!user?.tenantId) throw new HttpError(400, "TENANT_REQUIRED");
    const tenantId = user.tenantId;
    const required = user.requireRegisteredDevice;

    const { device, created } = await this.serialize(tenantId, input.hardwareId, async (tx) => {
      const existing = await tx.userDevice.findUnique({ where: { userId_publicKey: { userId, publicKey: input.publicKey } } });
      if (existing) return { device: existing, created: false };

      const owner = await tx.userDevice.findFirst({
        where: { hardwareId: input.hardwareId, status: "ACTIVE", userId: { not: userId } },
        select: { id: true },
      });
      if (owner) throw new HttpError(409, "DEVICE_BELONGS_TO_OTHER_PERSON");

      const active = await tx.userDevice.findFirst({ where: { userId, status: "ACTIVE" }, select: { id: true } });
      const status = !active || !required ? "ACTIVE" : "PENDING";
      // Solo queda la solicitud más nueva; si el nuevo entra activo, el anterior se da de baja.
      await tx.userDevice.updateMany({
        where: { userId, status: status === "ACTIVE" ? { in: ["ACTIVE", "PENDING"] } : "PENDING" },
        data: { status: "REVOKED", decidedAt: new Date(), decidedById: null },
      });
      const device = await tx.userDevice.create({
        data: {
          userId,
          hardwareId: input.hardwareId,
          publicKey: input.publicKey,
          platform: input.platform,
          model: input.model ?? null,
          biometric: input.biometric,
          status,
        },
      });
      return { device, created: true };
    });

    if (created) {
      await this.audit?.({
        action: device.status === "ACTIVE" ? "DEVICE_REGISTERED" : "DEVICE_REQUESTED",
        entityType: "UserDevice",
        entityId: device.id,
        userId: actor.id,
        userName: actor.name ?? undefined,
        newState: { status: device.status, platform: device.platform, model: device.model, biometric: device.biometric },
        metadata: { employeeId: userId },
      });
    }
    return { required, device: toDto(device) };
  }

  async list(userId: string) {
    const [user, devices] = await Promise.all([
      this.db.user.findUnique({ where: { id: userId }, select: { id: true, requireRegisteredDevice: true } }),
      this.db.userDevice.findMany({ where: { userId }, orderBy: { createdAt: "desc" }, take: 20 }),
    ]);
    if (!user) throw new HttpError(404, "USER_NOT_FOUND");
    return { required: user.requireRegisteredDevice, devices: devices.map(toDto) };
  }

  async setRequired(userId: string, required: boolean, actor: Actor) {
    const user = await this.db.user.findUnique({ where: { id: userId }, select: { requireRegisteredDevice: true } });
    if (!user) throw new HttpError(404, "USER_NOT_FOUND");
    if (user.requireRegisteredDevice !== required) {
      await this.db.user.update({ where: { id: userId }, data: { requireRegisteredDevice: required } });
      await this.audit?.({
        action: "DEVICE_REQUIREMENT_CHANGED",
        entityType: "User",
        entityId: userId,
        userId: actor.id,
        userName: actor.name ?? undefined,
        previousState: { requireRegisteredDevice: user.requireRegisteredDevice },
        newState: { requireRegisteredDevice: required },
      });
    }
    return this.list(userId);
  }

  async approve(id: string, actor: Actor) {
    const target = await this.db.userDevice.findUnique({ where: { id } });
    if (!target) throw new HttpError(404, "DEVICE_NOT_FOUND");
    if (target.status !== "PENDING") throw new HttpError(409, "DEVICE_NOT_PENDING");
    const device = await this.serialize(target.tenantId, target.hardwareId, async (tx) => {
      const owner = await tx.userDevice.findFirst({
        where: { hardwareId: target.hardwareId, status: "ACTIVE", userId: { not: target.userId } },
        select: { id: true },
      });
      if (owner) throw new HttpError(409, "DEVICE_BELONGS_TO_OTHER_PERSON");
      await tx.userDevice.updateMany({
        where: { userId: target.userId, status: "ACTIVE" },
        data: { status: "REVOKED", decidedAt: new Date(), decidedById: actor.id },
      });
      return tx.userDevice.update({
        where: { id },
        data: { status: "ACTIVE", decidedAt: new Date(), decidedById: actor.id },
      });
    });
    await this.logDecision("DEVICE_APPROVED", device, actor);
    return toDto(device);
  }

  async revoke(id: string, actor: Actor) {
    const target = await this.db.userDevice.findUnique({ where: { id } });
    if (!target) throw new HttpError(404, "DEVICE_NOT_FOUND");
    if (target.status === "REVOKED") return toDto(target);
    const device = await this.db.userDevice.update({
      where: { id },
      data: { status: "REVOKED", decidedAt: new Date(), decidedById: actor.id },
    });
    await this.logDecision("DEVICE_REVOKED", device, actor);
    return toDto(device);
  }

  /**
   * Teléfono que respalda una checada, o `null` si no aplica. Con «exigir
   * teléfono registrado» la checada solo pasa desde la app, firmada por la
   * llave biométrica del teléfono activo de la persona.
   */
  async verifyPunch(params: {
    userId: string;
    required: boolean;
    source: RemotePunchSource;
    clientEventId: string;
    type: string;
    device?: { id: string; signature: string };
  }): Promise<string | null> {
    const { userId, required, source, device } = params;
    if (required && source !== "APP") throw new HttpError(403, "DEVICE_REQUIRED");
    if (!device) {
      if (required) throw new HttpError(403, "DEVICE_SIGNATURE_REQUIRED");
      return null;
    }
    const row = await this.db.userDevice.findUnique({ where: { id: device.id } });
    const usable = row && row.userId === userId && row.status === "ACTIVE" && (row.biometric || !required);
    if (!usable) {
      if (required) throw new HttpError(403, "DEVICE_NOT_ACTIVE");
      return null;
    }
    const payload = punchSigningPayload({ userId, deviceId: row.id, clientEventId: params.clientEventId, type: params.type });
    if (!verifyPunchSignature(row.publicKey, payload, device.signature)) {
      if (required) throw new HttpError(403, "DEVICE_SIGNATURE_INVALID");
      return null;
    }
    await this.db.userDevice.update({ where: { id: row.id }, data: { lastUsedAt: new Date() } });
    return row.id;
  }

  private async logDecision(action: string, device: UserDevice, actor: Actor) {
    await this.audit?.({
      action,
      entityType: "UserDevice",
      entityId: device.id,
      userId: actor.id,
      userName: actor.name ?? undefined,
      newState: { status: device.status, platform: device.platform, model: device.model },
      metadata: { employeeId: device.userId },
    });
  }

  /** Serializa por teléfono: dos altas simultáneas del mismo `hardwareId` no se cruzan. */
  private async serialize<T>(tenantId: string, hardwareId: string, fn: (tx: Tx) => Promise<T>): Promise<T> {
    try {
      return await tenantTransaction(this.db, async (tx) => {
        await tx.$executeRawUnsafe("SELECT pg_advisory_xact_lock(hashtextextended($1, 0))", `device:${tenantId}:${hardwareId}`);
        return fn(tx as Tx);
      });
    } catch (error) {
      if (isUniqueViolation(error)) throw new HttpError(409, "DEVICE_BELONGS_TO_OTHER_PERSON");
      throw error;
    }
  }
}
