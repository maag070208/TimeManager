import { i18n } from "@shared/i18n";
import { durationParts } from "@shared/utils/dates";

/** «8 h 47 min», «3 días 2 h», «1 año 2 meses»: minutos en palabras del idioma activo. */
export const formatDuration = (minutes: number, maxUnits = 2): string =>
  durationParts(minutes, maxUnits)
    .map(({ unit, value }) => i18n.t(`common:duration.${unit}`, { count: value }))
    .join(" ");
