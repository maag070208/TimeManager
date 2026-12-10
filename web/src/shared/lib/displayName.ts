const LOWER_WORDS = new Set(["de", "del", "la", "las", "los", "y", "e", "van", "von"]);

/**
 * Nombre para mostrar: uno capturado todo en mayúsculas («MARTIN AMARO GARCIA»)
 * se muestra como «Martin Amaro Garcia». Los que ya traen mayúsculas y
 * minúsculas se dejan tal cual. Solo es presentación: el dato no cambia.
 */
export const displayName = (name: string | null | undefined): string => {
  const value = (name ?? "").trim();
  if (!/\p{L}/u.test(value) || value !== value.toLocaleUpperCase("es-MX")) return value;
  return value
    .toLocaleLowerCase("es-MX")
    .split(/(\s+|-)/)
    .map((part, index) =>
      index > 0 && LOWER_WORDS.has(part) ? part : part.charAt(0).toLocaleUpperCase("es-MX") + part.slice(1)
    )
    .join("");
};
