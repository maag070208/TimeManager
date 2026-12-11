/**
 * Tras publicar una versión nueva, una pestaña abierta desde antes pide
 * archivos de la versión anterior que ya no existen en el servidor. En vez de
 * mostrar un error, la página se recarga una vez y toma la versión nueva.
 */
const RELOAD_KEY = "tm-stale-build-reload";
const RETRY_AFTER_MS = 30_000;

/** El error es un archivo de la versión anterior que ya no está (Chrome, Firefox y Safari). */
export const isStaleBuildError = (error: unknown): boolean => {
  const message = error instanceof Error ? `${error.name} ${error.message}` : String(error ?? "");
  return /dynamically imported module|Importing a module script failed|error loading dynamically imported module|Unable to preload CSS|ChunkLoadError/i.test(message);
};

/** Puede recargar si no lo hizo hace poco (evita un ciclo si el servidor de verdad está caído). */
export const shouldReload = (lastReloadAt: number | null, now: number): boolean =>
  lastReloadAt === null || now - lastReloadAt > RETRY_AFTER_MS;

/** Recarga una vez; devuelve `false` si ya recargó hace poco y hay que mostrar el error. */
export const reloadForNewBuild = (): boolean => {
  const last = Number(sessionStorage.getItem(RELOAD_KEY)) || null;
  if (!shouldReload(last, Date.now())) return false;
  sessionStorage.setItem(RELOAD_KEY, String(Date.now()));
  window.location.reload();
  return true;
};
