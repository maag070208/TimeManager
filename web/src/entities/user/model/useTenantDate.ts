import { useSelector } from "react-redux";
import type { RootState } from "@app/store";
import { dateKeyInTimeZone, todayKeyInTimeZone } from "@shared/utils/dates";
import { getSelectedTenant } from "@shared/api/tenant";

/**
 * Zona horaria del cliente de la sesión (`GET /auth/me` → `tenant.timezone`).
 * `undefined` en personal de plataforma sin cliente elegido: los llamadores
 * deben caer a la zona del navegador.
 */
/** Código (slug) del cliente: el de la sesión o, para plataforma, el elegido. */
export const useTenantSlug = (): string | null =>
  useSelector((state: RootState) => state.auth.user?.tenant?.slug ?? null) ?? getSelectedTenant()?.slug ?? null;

/** Zona del cliente: la de la sesión o, para plataforma, la del cliente elegido. */
export const useTenantTimezone = (): string | undefined =>
  useSelector((state: RootState) => state.auth.user?.tenant?.timezone ?? undefined) ?? getSelectedTenant()?.timezone ?? undefined;

/** Clave `YYYY-MM-DD` del día de HOY en la zona del cliente. */
export const useTenantTodayKey = (): string => todayKeyInTimeZone(useTenantTimezone());

/** Clave `YYYY-MM-DD` de un instante en la zona del cliente. */
export const useTenantDateKey = (): ((date: Date) => string) => {
  const timezone = useTenantTimezone();
  return (date: Date) => dateKeyInTimeZone(date, timezone);
};
