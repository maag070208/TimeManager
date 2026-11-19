import { z, registry } from "@core/swagger/registry";
import { LANGUAGES } from "@core/i18n";

export const AuthUserSchema = z
  .object({
    id: z.string(),
    username: z.string(),
    email: z.string().nullish(),
    name: z.string(),
    role: z.string(),
    roles: z.array(z.string()),
    departmentId: z.string().nullish(),
    /** Si es true, la web no deja usar el sistema hasta cambiar la contraseña. */
    mustChangePassword: z.boolean().optional(),
  })
  .openapi("AuthUser");

export type AuthUser = z.infer<typeof AuthUserSchema>;

/** Cliente de la plataforma, tal como lo ve la sesión. */
export const TenantInfoSchema = z
  .object({
    id: z.string(),
    slug: z.string(),
    name: z.string(),
    timezone: z.string(),
    weekStartDay: z.number().int().min(0).max(6),
    disabledModules: z.array(z.string()).default([]),
    /** Canales de checada contratados (WEB/APP/CLOCK); la web y la app se adaptan. */
    punchChannels: z.array(z.enum(["WEB", "APP", "CLOCK"])).default(["WEB", "APP"]),
  })
  .openapi("TenantInfo");

export type TenantInfo = z.infer<typeof TenantInfoSchema>;

/** Alcance efectivo de un permiso (ver ROLES_Y_PERMISOS.md §2). */
export const ScopeSchema = z
  .enum(["NONE", "OWN", "AREA", "ALL"])
  .openapi("PermissionScope");

/**
 * `GET /auth/me`: el usuario de la sesión más lo que necesita su credencial
 * digital (la app la muestra al guardia). `photoUrl` sigue el contrato de
 * `/access/lookup`: ruta RELATIVA a la base del API (`/hr/:id/photo/raw`),
 * sin host ni `/api/v1`; `null` si no tiene foto.
 *
 * `permissions` mapea clave de permiso → alcance, y solo incluye los distintos
 * de NONE (p. ej. `{ "tickets.close": "AREA" }`). `language` es el idioma del
 * sistema (`sys_config.LANGUAGE`), que la web adopta para su interfaz.
 */
export const AuthMeSchema = AuthUserSchema.extend({
  employeeNumber: z.string().nullable(),
  jobTitle: z.string().nullable(),
  department: z.object({ id: z.string(), name: z.string() }).nullable(),
  /** Cliente del usuario; `null` = usuario de plataforma (ADMIN/SUPPORT). */
  tenant: TenantInfoSchema.nullable(),
  photoUrl: z.string().nullable(),
  permissions: z.record(z.string(), ScopeSchema),
  language: z.enum(LANGUAGES),
  /** Verificación en dos pasos activa (solo aplica a la plataforma). */
  totpEnabled: z.boolean(),
}).openapi("AuthMe");

export type AuthMe = z.infer<typeof AuthMeSchema>;

export const LoginInputSchema = z
  .object({
    username: z.string().min(1),
    password: z.string().min(1),
    /**
     * Slug del cliente (subdominio). Obligatorio para el personal de un
     * cliente; si no viene, solo pueden entrar usuarios de plataforma
     * (ADMIN/SUPPORT, sin cliente).
     */
    tenant: z.string().min(1).optional(),
  })
  .openapi("LoginInput");

export type LoginInput = z.infer<typeof LoginInputSchema>;

export const LoginResponseSchema = z
  .object({
    token: z.string(),
    refreshToken: z.string(),
    user: AuthUserSchema,
  })
  .openapi("LoginResponse");

export type LoginResponse = z.infer<typeof LoginResponseSchema>;

// ── Verificación en dos pasos del equipo de plataforma (TOTP) ───────────────

/**
 * `POST /auth/login` de una cuenta de plataforma (ADMIN/SUPPORT) con 2FA
 * obligatorio: en vez de tokens devuelve el paso que toca. Los tokens de
 * `enroll`/`verify` son JWT de propósito `totp` que caducan en 5 minutos.
 */
export const TotpChallengeSchema = z
  .union([
    z.object({ totpRequired: z.literal("enroll"), enrollmentToken: z.string() }),
    z.object({ totpRequired: z.literal("verify"), challengeToken: z.string() }),
  ])
  .openapi("TotpChallenge");

export type TotpChallenge = z.infer<typeof TotpChallengeSchema>;

/** El login devuelve la sesión o el reto de 2FA. */
export const LoginResultSchema = z.union([LoginResponseSchema, TotpChallengeSchema]).openapi("LoginResult");

export type LoginResult = z.infer<typeof LoginResultSchema>;

export const TotpEnrollInputSchema = z
  .object({ enrollmentToken: z.string().min(1) })
  .openapi("TotpEnrollInput");

export const TotpEnrollResponseSchema = z
  .object({
    secret: z.string(),
    /** `otpauth://totp/...` para el QR del autenticador. */
    otpauthUri: z.string(),
  })
  .openapi("TotpEnrollResponse");

export type TotpEnrollResponse = z.infer<typeof TotpEnrollResponseSchema>;

export const TotpConfirmInputSchema = z
  .object({
    enrollmentToken: z.string().min(1),
    code: z.string().min(1),
  })
  .openapi("TotpConfirmInput");

/** Confirmar el alta devuelve la sesión y los códigos de respaldo (una sola vez). */
export const TotpConfirmedLoginSchema = LoginResponseSchema.extend({
  backupCodes: z.array(z.string()),
}).openapi("TotpConfirmedLogin");

export type TotpConfirmedLogin = z.infer<typeof TotpConfirmedLoginSchema>;

export const TotpVerifyInputSchema = z
  .object({
    challengeToken: z.string().min(1),
    /** TOTP de 6 dígitos o un código de respaldo (`xxxx-xxxx`). */
    code: z.string().min(1),
  })
  .openapi("TotpVerifyInput");

/** Desactivar o regenerar respaldos: exige la contraseña y un código vigente. */
export const TotpPasswordCodeInputSchema = z
  .object({
    password: z.string().min(1),
    code: z.string().min(1),
  })
  .openapi("TotpPasswordCodeInput");

export const TotpBackupCodesResponseSchema = z
  .object({ backupCodes: z.array(z.string()) })
  .openapi("TotpBackupCodesResponse");

/** Cambio de la propia contraseña (obligatorio con una provisional). */
export const ChangePasswordInputSchema = z
  .object({
    currentPassword: z.string().min(1),
    newPassword: z.string().min(12, "PASSWORD_MIN_LENGTH"),
  })
  .openapi("ChangePasswordInput");

export type ChangePasswordInput = z.infer<typeof ChangePasswordInputSchema>;

export const RefreshInputSchema = z
  .object({ refreshToken: z.string().min(1) })
  .openapi("RefreshInput");

export type RefreshInput = z.infer<typeof RefreshInputSchema>;

export const RefreshResponseSchema = z
  .object({ token: z.string(), refreshToken: z.string() })
  .openapi("RefreshResponse");

export type RefreshResponse = z.infer<typeof RefreshResponseSchema>;

registry.register("AuthUser", AuthUserSchema);
registry.register("TenantInfo", TenantInfoSchema);
registry.register("PermissionScope", ScopeSchema);
registry.register("AuthMe", AuthMeSchema);
registry.register("LoginInput", LoginInputSchema);
registry.register("LoginResponse", LoginResponseSchema);
registry.register("LoginResult", LoginResultSchema);
registry.register("TotpChallenge", TotpChallengeSchema);
registry.register("TotpEnrollInput", TotpEnrollInputSchema);
registry.register("TotpEnrollResponse", TotpEnrollResponseSchema);
registry.register("TotpConfirmInput", TotpConfirmInputSchema);
registry.register("TotpConfirmedLogin", TotpConfirmedLoginSchema);
registry.register("TotpVerifyInput", TotpVerifyInputSchema);
registry.register("TotpPasswordCodeInput", TotpPasswordCodeInputSchema);
registry.register("TotpBackupCodesResponse", TotpBackupCodesResponseSchema);
registry.register("RefreshInput", RefreshInputSchema);
registry.register("RefreshResponse", RefreshResponseSchema);