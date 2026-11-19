/**
 * Máquina de estados del login con verificación en dos pasos (TOTP). Puro: sin
 * BD ni entorno, para probarla con tiempo/estado fijo y reusarla en el login.
 *
 * Solo aplica al equipo de plataforma: usuarios sin cliente (`tenantId` NULL) y
 * rol `ADMIN` o `SUPPORT`. Las cuentas de clientes entran como siempre.
 */
export type TotpLoginStage = "enroll" | "verify";

export const PLATFORM_2FA_ROLES: readonly string[] = ["ADMIN", "SUPPORT"];

export interface TotpAccount {
  tenantId: string | null;
  role: string;
  /** `null` = nunca confirmó el alta del autenticador. */
  enabledAt: Date | null;
}

export const isPlatformTwoFactorAccount = (account: Pick<TotpAccount, "tenantId" | "role">): boolean =>
  account.tenantId === null && PLATFORM_2FA_ROLES.includes(account.role);

/**
 * Etapa que exige el login: `enroll` si todavía no hay TOTP confirmado,
 * `verify` si ya está activo, `null` si la cuenta entra sin 2FA (cliente o
 * aplicación con `TOTP_ENFORCED` apagado).
 */
export const totpLoginStage = (account: TotpAccount, enforced: boolean): TotpLoginStage | null => {
  if (!enforced || !isPlatformTwoFactorAccount(account)) return null;
  return account.enabledAt ? "verify" : "enroll";
};
