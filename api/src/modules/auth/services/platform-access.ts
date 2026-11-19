/**
 * Candado del login de plataforma (sin empresa). La app de clientes manda
 * `X-Client-Version: app/...`; solo la app interna puede pedir ese login,
 * identificándose con `X-App-Variant: platform`. La web y las herramientas
 * internas (bots, pruebas, scripts) siguen entrando sin ese header.
 *
 * El header no es un secreto: la barrera real son las credenciales del equipo
 * CheckLab y el 2FA pendiente para ADMIN/SUPPORT. Esto evita que la app de
 * clientes —o una cuenta de cliente curiosa— tenga siquiera la puerta.
 */
export const APP_VARIANT_PLATFORM = "platform";

export const platformLoginAllowed = (input: {
  /** Cliente del login; con empresa es el login normal y no se filtra. */
  tenant?: string | null;
  /** `X-Client-Version`: la web manda `web/…`, la app `app/…`. */
  clientVersion?: string | null;
  /** `X-App-Variant`: solo la app interna manda `platform`. */
  appVariant?: string | null;
}): boolean => {
  if (input.tenant) return true;
  const fromApp = (input.clientVersion ?? "").trim().toLowerCase().startsWith("app/");
  if (!fromApp) return true;
  return (input.appVariant ?? "").trim().toLowerCase() === APP_VARIANT_PLATFORM;
};
