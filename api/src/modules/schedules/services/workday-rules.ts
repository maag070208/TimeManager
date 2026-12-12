import { startOfLocalDay } from "@core/utils/timezone";
import { weeklyLimitForYear } from "@modules/nom/services/nom-settings.service";

/**
 * Regla única del cálculo de una jornada (horas programadas, tiempo extra y
 * faltante) a partir de las sesiones del reloj de un día. La usan las horas
 * extra (`ScheduleService.computeOvertimeDays`, lo que aprueban los jefes) y el
 * reporte semanal de asistencia, así que los dos muestran el mismo número.
 */

const MS_PER_MINUTE = 60 * 1000;

/** Jornada que se supone para quien no tiene horario asignado. */
export const DEFAULT_WORKDAY_MIN = 8 * 60;
/** Mínimo de tiempo extra que cuenta sin horario (el default de `Schedule.minOvertimeMin`). */
export const DEFAULT_MIN_OVERTIME_MIN = 60;

/** "HH:mm" → minutos desde medianoche. */
export const toMinutes = (hhmm: string | null): number => {
  if (!hhmm) return 0;
  const [h, m] = hhmm.split(":").map(Number);
  return (h || 0) * 60 + (m || 0);
};

/** Día de la semana 1..7 (1=Lunes) de una clave `YYYY-MM-DD`. */
export const weekdayOf = (dayKey: string): number => {
  const js = new Date(`${dayKey}T00:00:00Z`).getUTCDay(); // 0=Dom
  return js === 0 ? 7 : js;
};

/** Día local `YYYY-MM-DD` como instante UTC-medianoche (mismo criterio que `ScheduleAssignment.validFrom`). */
export const toUtcDate = (dayKey: string): Date => new Date(`${dayKey}T00:00:00.000Z`);

/** Clave `YYYY-MM-DD` de una fecha guardada como UTC-medianoche. */
export const dateKeyOf = (date: Date): string => date.toISOString().slice(0, 10);

/** Minutos de un tramo; si `to` es menor, el tramo cruza la medianoche. */
export const minutesBetween = (from: string | null, to: string | null): number => {
  if (!from || !to) return 0;
  const diff = toMinutes(to) - toMinutes(from);
  return diff > 0 ? diff : diff + 24 * 60;
};

export type ShiftType = "DIURNA" | "NOCTURNA" | "MIXTA";

/** Minutos de un tramo dentro de la ventana nocturna [20:00, 06:00). */
const nocturnalMinutes = (from: number, to: number): number => {
  let count = 0;
  for (let minute = from; minute < to; minute += 1) {
    const clock = ((minute % (24 * 60)) + 24 * 60) % (24 * 60);
    if (clock >= 20 * 60 || clock < 6 * 60) count += 1;
  }
  return count;
};

/**
 * Tipo de turno del art. 60 a partir del horario del día: diurna (6:00-20:00),
 * nocturna (20:00-6:00) o mixta cuando abarca ambos periodos con menos de
 * 3.5 h nocturnas. Los tramos que cruzan medianoche se manejan igual.
 */
export const shiftTypeOf = (day: {
  startTime: string | null;
  endTime: string | null;
  splitStartTime: string | null;
  splitEndTime: string | null;
} | null | undefined): ShiftType | null => {
  if (!day?.startTime || !day?.endTime) return null;
  const ranges: Array<[number, number]> = [];
  const first = [toMinutes(day.startTime), toMinutes(day.endTime)] as [number, number];
  ranges.push([first[0], first[1] > first[0] ? first[1] : first[1] + 24 * 60]);
  if (day.splitStartTime && day.splitEndTime) {
    const split = [toMinutes(day.splitStartTime), toMinutes(day.splitEndTime)] as [number, number];
    ranges.push([split[0], split[1] > split[0] ? split[1] : split[1] + 24 * 60]);
  }
  let night = 0;
  let total = 0;
  for (const [from, to] of ranges) {
    night += nocturnalMinutes(from, to);
    total += to - from;
  }
  if (night === 0) return "DIURNA";
  if (night >= total) return "NOCTURNA";
  return night < 210 ? "MIXTA" : "NOCTURNA";
};

/**
 * Minutos de comida que se descuentan en un día: la ventana del día
 * (`mealStartTime`–`mealEndTime`) si tiene, si no los `mealBreakMin` del horario.
 */
export const mealMinutesOf = (
  day: { mealStartTime?: string | null; mealEndTime?: string | null },
  mealBreakMin: number
): number => (day.mealStartTime && day.mealEndTime ? minutesBetween(day.mealStartTime, day.mealEndTime) : mealBreakMin);

/** Minutos entre la salida de un tramo y la entrada del siguiente en el día (la comida checada). */
const pauseMinutes = (sessions: WorkdaySession[]): number => {
  const spans = sessions
    .filter((s) => s.entryAt && s.exitAt)
    .map((s) => [new Date(s.entryAt!).getTime(), new Date(s.exitAt!).getTime()] as const)
    .sort((a, b) => a[0] - b[0]);
  let pause = 0;
  for (let i = 1; i < spans.length; i += 1) pause += Math.max(0, spans[i][0] - spans[i - 1][1]);
  return Math.round(pause / MS_PER_MINUTE);
};

export interface WorkdaySchedule {
  name: string;
  entryToleranceMin: number;
  exitToleranceMin: number;
  mealBreakMin: number;
  minOvertimeMin: number;
  crossesMidnight: boolean;
  days: Array<{
    weekday: number;
    startTime: string | null;
    endTime: string | null;
    splitStartTime: string | null;
    splitEndTime: string | null;
    mealStartTime?: string | null;
    mealEndTime?: string | null;
    restDay: boolean;
  }>;
}

/** Entrada programada del día como instante (null en descanso o sin horario). */
export const scheduledStartAt = (schedule: WorkdaySchedule | null, dayKey: string, timezone: string): Date | null => {
  const day = schedule?.days.find((d) => d.weekday === weekdayOf(dayKey));
  if (!day || day.restDay || !day.startTime) return null;
  return new Date(startOfLocalDay(dayKey, timezone).getTime() + toMinutes(day.startTime) * MS_PER_MINUTE);
};

/**
 * Retardo de la primera entrada contra la entrada programada (primer tramo):
 * los minutos completos de atraso si pasan la tolerancia, si no 0. Misma regla
 * para Asistencias y para lo que ve la persona en Mi jornada.
 */
export const lateMinutesOf = (schedule: WorkdaySchedule | null, dayKey: string, timezone: string, firstEntryAt: Date): number => {
  const start = scheduledStartAt(schedule, dayKey, timezone);
  if (!schedule || !start) return 0;
  const late = Math.round((firstEntryAt.getTime() - start.getTime()) / MS_PER_MINUTE);
  return late > schedule.entryToleranceMin ? late : 0;
};

/** Turno programado del día ("14:00-22:00 / 16:00-20:00"); null en descanso o sin horario. */
export const shiftOf = (schedule: WorkdaySchedule | null, dayKey: string): string | null => {
  const day = schedule?.days.find((d) => d.weekday === weekdayOf(dayKey));
  if (!day || day.restDay || !day.startTime || !day.endTime) return null;
  const split = day.splitStartTime && day.splitEndTime ? ` / ${day.splitStartTime}-${day.splitEndTime}` : "";
  return `${day.startTime}-${day.endTime}${split}`;
};

/** Lo que el cálculo necesita de una sesión del reloj (entrada/salida emparejadas). */
export interface WorkdaySession {
  entryAt?: string | null;
  exitAt: string | null;
  workedMinutes: number;
}

export interface Workday {
  workedMin: number;
  /** Jornada programada (0 en descanso; `DEFAULT_WORKDAY_MIN` sin horario). */
  scheduledMin: number;
  extraMin: number;
  /** Lo que faltó para cubrir la jornada, si trabajó (0 si no checó). */
  missingMin: number;
  /** Retardo: minutos después de la entrada programada, si pasó la tolerancia (0 si llegó a tiempo). */
  lateMin: number;
  restDay: boolean;
  scheduleName: string | null;
  withoutSchedule: boolean;
}

/**
 * Tiempo extra de un día:
 * - Día laboral: lo trabajado DESPUÉS de la salida programada (último tramo),
 *   menos la tolerancia de salida, si alcanza el mínimo del horario.
 * - Descanso: todo lo trabajado, si alcanza el mínimo.
 * - Sin horario: no genera tiempo extra (SCHEDULES.md §6).
 *
 * Retardo (`lateMin`): primera entrada después de la entrada programada del
 * primer tramo, cuando supera la tolerancia de entrada del horario.
 */
export const computeWorkday = (
  dayKey: string,
  sessions: WorkdaySession[],
  schedule: WorkdaySchedule | null,
  timezone: string,
  hasDistributionAgreement = false,
  mealCountsAsWorked = false
): Workday => {
  const punchedMin = sessions.reduce((acc, s) => acc + s.workedMinutes, 0);
  const workday = schedule?.days.find((d) => d.weekday === weekdayOf(dayKey));
  // Art. 64: si no puede salir a comer, la comida es trabajo. Sin checada de
  // comida ya va dentro del tramo; si la checó, se suma la pausa hasta la comida del horario.
  const workedMin =
    mealCountsAsWorked && workday && !workday.restDay
      ? punchedMin + Math.min(pauseMinutes(sessions), mealMinutesOf(workday, schedule!.mealBreakMin))
      : punchedMin;

  if (!schedule) {
    // Sin horario no hay con qué comparar: NO se genera tiempo extra (el día se
    // marca `withoutSchedule`). Ver SCHEDULES.md §6.
    const over = workedMin - DEFAULT_WORKDAY_MIN;
    return {
      workedMin,
      scheduledMin: DEFAULT_WORKDAY_MIN,
      extraMin: 0,
      missingMin: workedMin > 0 ? Math.max(0, -over) : 0,
      lateMin: 0,
      restDay: false,
      scheduleName: null,
      withoutSchedule: true,
    };
  }

  const day = workday;
  if (!day || day.restDay) {
    return {
      workedMin,
      scheduledMin: 0,
      extraMin: workedMin > 0 && workedMin >= schedule.minOvertimeMin ? workedMin : 0,
      missingMin: 0,
      lateMin: 0,
      restDay: true,
      scheduleName: schedule.name,
      withoutSchedule: false,
    };
  }

  const scheduledMin = Math.max(
    0,
    minutesBetween(day.startTime, day.endTime) +
      (day.splitStartTime && day.splitEndTime ? minutesBetween(day.splitStartTime, day.splitEndTime) : 0) -
      (mealCountsAsWorked ? 0 : mealMinutesOf(day, schedule.mealBreakMin))
  );

  // RJ-08: la jornada ordinaria diaria se topa al estándar del turno (8/7/7.5 h)
  // salvo convenio de distribución (art. 58). El exceso es tiempo extra.
  const shift = shiftTypeOf(day);
  const standardMin = shift === "NOCTURNA" ? 7 * 60 : shift === "MIXTA" ? 7 * 60 + 30 : 8 * 60;
  const ordinaryScheduled = hasDistributionAgreement ? scheduledMin : Math.min(scheduledMin, standardMin);

  const dayStartMs = startOfLocalDay(dayKey, timezone).getTime();

  const firstEntry = sessions
    .map((s) => (s.entryAt ? new Date(s.entryAt).getTime() : Infinity))
    .reduce((a, b) => Math.min(a, b), Infinity);
  const lateMin = Number.isFinite(firstEntry) ? lateMinutesOf(schedule, dayKey, timezone, new Date(firstEntry)) : 0;

  let extraMin = 0;
  // Salida programada (último tramo) como instante local.
  const scheduledEnd = day.splitEndTime ?? day.endTime;
  if (scheduledEnd) {
    const crosses = schedule.crossesMidnight || toMinutes(scheduledEnd) <= toMinutes(day.startTime);
    const exitMs = dayStartMs + (toMinutes(scheduledEnd) + (crosses ? 24 * 60 : 0)) * MS_PER_MINUTE;
    // Solo cuenta lo trabajado de verdad después de la salida programada: una
    // sesión que empieza y termina después no "hereda" el hueco intermedio.
    const workedAfterExit = sessions.reduce((sum, s) => {
      if (!s.entryAt || !s.exitAt) return sum;
      const from = Math.max(new Date(s.entryAt).getTime(), exitMs);
      const to = new Date(s.exitAt).getTime();
      return sum + Math.max(0, to - from);
    }, 0);
    if (workedAfterExit > 0) {
      const afterExit = Math.round(workedAfterExit / MS_PER_MINUTE);
      const dayExtra = Math.max(0, afterExit - schedule.exitToleranceMin);
      if (dayExtra > 0 && dayExtra >= schedule.minOvertimeMin) extraMin = dayExtra;
    }
  }

  // Solo el exceso que viene del HORARIO sobre el estándar del turno se separa
  // como extra; el extra real después de la salida ya lo calcula `dayExtra`.
  const overOrdinary =
    scheduledMin > ordinaryScheduled
      ? Math.max(0, Math.min(workedMin, scheduledMin) - ordinaryScheduled)
      : 0;
  if (overOrdinary >= schedule.minOvertimeMin) extraMin = Math.max(extraMin, overOrdinary);

  return {
    workedMin,
    scheduledMin: ordinaryScheduled,
    extraMin,
    missingMin: workedMin > 0 ? Math.max(0, ordinaryScheduled - workedMin) : 0,
    lateMin,
    restDay: false,
    scheduleName: schedule.name,
    withoutSchedule: false,
  };
};

export interface ScheduleValidationDay {
  weekday: number;
  startTime: string | null;
  endTime: string | null;
  splitStartTime: string | null;
  splitEndTime: string | null;
  mealStartTime?: string | null;
  mealEndTime?: string | null;
  restDay: boolean;
}

export interface ScheduleValidationResult {
  valid: boolean;
  weeklyMinutes: number;
  legalWeeklyMinutes: number;
  violations: string[];
  warnings: string[];
  /** Jornada diaria máxima del horario (para proponer el ajuste H-03). */
  maxDailyMinutes: number;
}

/**
 * Validación H-02 de un horario (arts. 58-61, 63 y 69):
 * - la semana ordinaria no puede pasar del máximo del año de vigencia,
 * - debe incluir al menos un día de descanso (no 7 días trabajados),
 * - avisa (no bloquea) si un día pasa del máximo estándar del turno o si una
 *   jornada continua no declara descanso.
 */
const maxDailyMinutesForShift = (shift: ShiftType | null): number => {
  if (shift === "NOCTURNA") return 7 * 60;
  if (shift === "MIXTA") return 7 * 60 + 30;
  return 8 * 60;
};

export const validateScheduleLegality = (
  input: { days: ScheduleValidationDay[]; mealBreakMin: number },
  year: number = new Date().getUTCFullYear()
): ScheduleValidationResult => {
  const violations: string[] = [];
  const warnings: string[] = [];
  const legalWeeklyMinutes = weeklyLimitForYear(year);

  let weeklyMinutes = 0;
  let maxDailyMinutes = 0;
  let workedDays = 0;
  for (const day of input.days) {
    if (day.restDay || !day.startTime || !day.endTime) continue;
    workedDays += 1;
    const minutes =
      minutesBetween(day.startTime, day.endTime) +
      (day.splitStartTime && day.splitEndTime
        ? minutesBetween(day.splitStartTime, day.splitEndTime)
        : 0);
    const meal = mealMinutesOf(day, input.mealBreakMin);
    const net = Math.max(0, minutes - meal);
    weeklyMinutes += net;
    maxDailyMinutes = Math.max(maxDailyMinutes, net);

    const shift = shiftTypeOf(day);
    if (net > 12 * 60) violations.push(`DIA_MAYOR_12H:${day.weekday}`);
    else if (net > maxDailyMinutesForShift(shift)) warnings.push(`DIA_MAYOR_ESTANDAR:${day.weekday}`);
    const continuous = !day.splitStartTime && !day.splitEndTime;
    if (continuous && net >= 6 * 60 && meal < 30) {
      warnings.push(`DESCANSO_NO_DECLARADO:${day.weekday}`);
    }
  }

  if (weeklyMinutes > legalWeeklyMinutes) violations.push("SEMANA_MAYOR_LEGAL");
  if (workedDays === 7) violations.push("SIN_DIA_DE_DESCANSO");

  return {
    valid: violations.length === 0,
    weeklyMinutes,
    legalWeeklyMinutes,
    violations,
    warnings,
    maxDailyMinutes,
  };
};
