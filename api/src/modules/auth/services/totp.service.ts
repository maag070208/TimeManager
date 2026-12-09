import { Prisma, type PrismaClient, type User } from "@prisma/client";
import { prismaClient } from "@core/config/database";
import { HttpError } from "@core/middlewares/error.middleware";
import { comparePassword, verifyTotpToken, type TotpTokenStage } from "@core/utils/security";
import { openText, sealText, SecretDecryptionError } from "@core/utils/crypto";
import {
  generateBackupCodes,
  generateTotpSecret,
  hashBackupCode,
  matchesBackupCode,
  otpauthUri,
  verifyTotpCode,
} from "@core/utils/totp";
import { issueSession } from "./session";
import { isPlatformTwoFactorAccount } from "./totp-policy";
import type {
  LoginResponse,
  TotpConfirmedLogin,
  TotpEnrollResponse,
} from "../models/dto/auth.dto";

type UserWithRoles = User & { extraRoles?: Array<{ role: string }> };

/**
 * Verificación en dos pasos (TOTP) del equipo de plataforma. El secreto se
 * guarda cifrado; el login emite un JWT de propósito `totp` de 5 minutos para
 * configurarlo (`enroll`) o completar el reto (`verify`), y solo entonces se
 * entrega la sesión normal. Los códigos de respaldo se guardan hasheados y se
 * consumen al usarse.
 */
export class TotpService {
  constructor(private readonly db: PrismaClient = prismaClient) {}

  /** `POST /auth/totp/enroll`: crea (o devuelve) el secreto y la URI del QR. */
  async enroll(enrollmentToken: string): Promise<TotpEnrollResponse> {
    const user = await this.userFromToken(enrollmentToken, "enroll");
    if (user.totpEnabledAt) throw new HttpError(409, "TOTP_ALREADY_ENABLED");
    const secret = this.pendingSecret(user.totpSecret) ?? (await this.createSecret(user.id));
    return { secret, otpauthUri: otpauthUri(secret, user.username) };
  }

  /**
   * Secreto aún sin confirmar. Si se cifró con otra clave (otro entorno sobre la
   * misma base), no sirve a nadie: se descarta y `enroll` genera uno nuevo.
   */
  private pendingSecret(sealed: string | null): string | null {
    try {
      return openText(sealed);
    } catch (error) {
      if (error instanceof SecretDecryptionError) return null;
      throw error;
    }
  }

  /** `POST /auth/totp/enroll/confirm`: valida el primer código y entrega la sesión. */
  async confirm(enrollmentToken: string, code: string): Promise<TotpConfirmedLogin> {
    const user = await this.userFromToken(enrollmentToken, "enroll");
    if (user.totpEnabledAt) throw new HttpError(409, "TOTP_ALREADY_ENABLED");
    const secret = openText(user.totpSecret);
    if (!secret) throw new HttpError(409, "TOTP_NOT_ENABLED");
    if (!verifyTotpCode(secret, code)) throw new HttpError(401, "TOTP_CODE_INVALID");

    const backupCodes = generateBackupCodes();
    const updated = await this.db.user.update({
      where: { id: user.id },
      data: { totpEnabledAt: new Date(), totpBackupCodes: backupCodes.map(hashBackupCode) },
    });
    await this.audit(user, "USER_TOTP_ENABLED", { backupCodes: backupCodes.length });
    return { ...issueSession({ ...updated, extraRoles: user.extraRoles }), backupCodes };
  }

  /** `POST /auth/totp/verify`: completa el login con TOTP o un código de respaldo. */
  async verify(challengeToken: string, code: string): Promise<LoginResponse> {
    const user = await this.userFromToken(challengeToken, "verify");
    const secret = this.requireEnabled(user);
    if (!(await this.consumeCode(user, secret, code))) {
      throw new HttpError(401, "TOTP_CODE_INVALID");
    }
    return issueSession(user);
  }

  /** `POST /auth/totp/disable` (Bearer): contraseña + código vigente. */
  async disable(userId: string, password: string, code: string): Promise<void> {
    const user = await this.loadUser(userId);
    await this.assertPassword(user, password);
    const secret = this.requireEnabled(user);
    if (!(await this.consumeCode(user, secret, code))) {
      throw new HttpError(401, "TOTP_CODE_INVALID");
    }
    await this.db.user.update({
      where: { id: user.id },
      data: { totpSecret: null, totpEnabledAt: null, totpBackupCodes: Prisma.DbNull },
    });
    await this.audit(user, "USER_TOTP_DISABLED");
  }

  /** `POST /auth/totp/backup-codes` (Bearer): rota los 8 códigos de respaldo. */
  async rotateBackupCodes(userId: string, password: string, code: string): Promise<{ backupCodes: string[] }> {
    const user = await this.loadUser(userId);
    await this.assertPassword(user, password);
    const secret = this.requireEnabled(user);
    if (!(await this.consumeCode(user, secret, code))) {
      throw new HttpError(401, "TOTP_CODE_INVALID");
    }
    const backupCodes = generateBackupCodes();
    await this.db.user.update({
      where: { id: user.id },
      data: { totpBackupCodes: backupCodes.map(hashBackupCode) },
    });
    await this.audit(user, "USER_TOTP_BACKUP_CODES_ROTATED", { backupCodes: backupCodes.length });
    return { backupCodes };
  }

  private async createSecret(userId: string): Promise<string> {
    const secret = generateTotpSecret();
    await this.db.user.update({ where: { id: userId }, data: { totpSecret: sealText(secret) } });
    return secret;
  }

  /** Usuario del token de 2FA: de plataforma, ADMIN/SUPPORT, activo y con la etapa pedida. */
  private async userFromToken(token: string, stage: TotpTokenStage): Promise<UserWithRoles> {
    let userId: string;
    try {
      userId = verifyTotpToken(token, stage).sub;
    } catch {
      throw new HttpError(401, "TOTP_TOKEN_INVALID");
    }
    const user = await this.loadUser(userId);
    if (!user.active || !isPlatformTwoFactorAccount(user)) {
      throw new HttpError(401, "TOTP_TOKEN_INVALID");
    }
    return user;
  }

  private async loadUser(userId: string): Promise<UserWithRoles> {
    const user = await this.db.user.findUnique({
      where: { id: userId },
      include: { extraRoles: { select: { role: true } } },
    });
    if (!user) throw new HttpError(401, "TOTP_TOKEN_INVALID");
    return user;
  }

  private async assertPassword(user: User, password: string): Promise<void> {
    if (!(await comparePassword(password, user.password))) {
      throw new HttpError(400, "INVALID_PASSWORD");
    }
  }

  /** El secreto descifrado; si el alta no está confirmada, no hay 2FA que operar. */
  private requireEnabled(user: User): string {
    const secret = openText(user.totpSecret);
    if (!secret || !user.totpEnabledAt) throw new HttpError(409, "TOTP_NOT_ENABLED");
    return secret;
  }

  /**
   * Valida el código: TOTP de 6 dígitos o un código de respaldo, que se consume
   * (un solo uso). Devuelve `false` sin revelar cuál de los dos falló.
   */
  private async consumeCode(user: UserWithRoles, secret: string, code: string): Promise<boolean> {
    const normalized = (code ?? "").trim();
    if (/^\d{6}$/.test(normalized)) return verifyTotpCode(secret, normalized);

    const hashes = Array.isArray(user.totpBackupCodes)
      ? user.totpBackupCodes.filter((value): value is string => typeof value === "string")
      : [];
    const index = hashes.findIndex((hash) => matchesBackupCode(hash, normalized));
    if (index === -1) return false;
    const remaining = [...hashes.slice(0, index), ...hashes.slice(index + 1)];
    await this.db.user.update({ where: { id: user.id }, data: { totpBackupCodes: remaining } });
    user.totpBackupCodes = remaining;
    return true;
  }

  private async audit(user: User, action: string, metadata?: Prisma.InputJsonObject): Promise<void> {
    await this.db.auditLog
      .create({
        data: {
          action,
          module: "Auth",
          entityType: "User",
          entityId: user.id,
          userId: user.id,
          userName: user.username,
          metadata: metadata ?? { source: "platform-2fa" },
        },
      })
      .catch(() => undefined);
  }
}
