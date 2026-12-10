import { i18n } from "@shared/i18n";
import { durationParts } from "@shared/utils/dates";

/** «8 h 47 min», «3 días 2 h», «1 año 2 meses»: minutos en palabras del idioma activo. */
export const formatDuration = (minutes: number, maxUnits = 2): string =>
  durationParts(minutes, maxUnits)
    .map(({ unit, value }) => i18n.t(`common:duration.${unit}`, { count: value }))
    .join(" ");

/** Tiempo trabajado: solo horas y minutos («48 h», «8 h 2 min»); nunca días. */
export const formatHours = (minutes: number): string => {
  const total = Math.max(0, Math.round(minutes));
  const hours = Math.floor(total / 60);
  const rest = total % 60;
  const parts = [
    hours > 0 ? i18n.t("common:duration.hour", { count: hours }) : null,
    rest > 0 || hours === 0 ? i18n.t("common:duration.minute", { count: rest }) : null,
  ];
  return parts.filter(Boolean).join(" ");
};
