import { HttpError } from "@core/middlewares/error.middleware";
import type { RemotePunchDirection } from "../models/entity/nom.entity";

/**
 * Reglas de secuencia de la checada remota (F2-07), puras para poder probarlas
 * sin BD. Se calculan con el estado del día del cliente: la última checada de
 * hoy y el tipo que se intenta registrar.
 */

/**
 * Tipos válidos como siguiente paso. `[]` = el día ya está cerrado.
 *
 * Con la comida apagada por el cliente el día es entrada → salida. Quien ya
 * había salido a comer cuando se apagó puede regresar o salir: no se queda
 * atorado.
 */
export const expectedNextTypes = (
  lastType: RemotePunchDirection | null,
  lastIsToday: boolean,
  lunchEnabled = true
): RemotePunchDirection[] => {
  if (!lastIsToday || lastType === null) return ["ENTRY"];
  switch (lastType) {
    case "ENTRY":
      return lunchEnabled ? ["LUNCH_START", "EXIT"] : ["EXIT"];
    case "LUNCH_START":
      return lunchEnabled ? ["LUNCH_END"] : ["LUNCH_END", "EXIT"];
    case "LUNCH_END":
      return ["EXIT"];
    case "EXIT":
      return [];
  }
};

/**
 * Valida el paso y lanza el 409 que corresponde: `WORKDAY_ALREADY_CLOSED` si
 * hoy ya salió, `INVALID_PUNCH_SEQUENCE` con lo que sí se esperaba en otro caso.
 */
export const assertPunchSequence = (
  type: RemotePunchDirection,
  lastType: RemotePunchDirection | null,
  lastIsToday: boolean,
  lunchEnabled = true
): void => {
  if (lastIsToday && lastType === "EXIT") {
    throw new HttpError(409, "WORKDAY_ALREADY_CLOSED");
  }
  const expected = expectedNextTypes(lastType, lastIsToday, lunchEnabled);
  if (!expected.includes(type)) {
    throw new HttpError(409, "INVALID_PUNCH_SEQUENCE", { type, expected });
  }
};

/**
 * Reacomodo del día cuando entra una checada olvidada: recorre las checadas en
 * orden de hora y, a cada una que ya no encaja en la secuencia, le asigna el
 * paso que toca (la última pasa a salida si se puede). La checada nueva
 * (`fixedId`) conserva el tipo que pidió la persona. Devuelve solo los cambios.
 */
export const resequenceDay = (
  punches: Array<{ id: string; type: RemotePunchDirection; at: Date }>,
  fixedId: string,
  lunchEnabled = true
): Array<{ id: string; from: RemotePunchDirection; to: RemotePunchDirection }> => {
  const ordered = [...punches].sort((a, b) => a.at.getTime() - b.at.getTime());
  const changes: Array<{ id: string; from: RemotePunchDirection; to: RemotePunchDirection }> = [];
  let last: RemotePunchDirection | null = null;
  ordered.forEach((punch, index) => {
    const expected = expectedNextTypes(last, last !== null, lunchEnabled);
    let type = punch.type;
    if (punch.id !== fixedId && expected.length > 0 && !expected.includes(type)) {
      const isLast = index === ordered.length - 1;
      type = isLast && expected.includes("EXIT") ? "EXIT" : expected[0];
      changes.push({ id: punch.id, from: punch.type, to: type });
    }
    last = type;
  });
  return changes;
};
