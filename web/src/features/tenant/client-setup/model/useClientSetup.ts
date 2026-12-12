import { useEffect, useState } from "react";
import { useDispatch, useSelector } from "react-redux";
import type { AppDispatch } from "@app/store";
import { departmentsApi, type Department } from "@entities/department";
import { payrollApi, type PayrollPosition } from "@entities/payroll";
import { nomApi } from "@entities/nom";
import { scheduleApi, type Schedule, type ScheduleDayInput } from "@entities/schedule";
import { meThunk, useTenantTodayKey, usersApi } from "@entities/user";
import { errorMessage } from "@shared/api/errors";
import { getSelectedTenant, tenantLoginUrl } from "@shared/api/tenant";
import { generatePassword } from "@shared/lib/password";
import type { CreatedAccess } from "@shared/ui/access-card";
import type { RootState } from "@app/store";

/** Horario rápido: mismos días y horas toda la semana; los demás días son de descanso. */
export interface QuickSchedule {
  weekdays: number[];
  start: string;
  end: string;
  mealMin: number;
}

export interface QuickPerson {
  name: string;
  paternalSurname: string;
  employeeNumber: string;
  departmentId: string;
  jobTitle: string;
  scheduleId: string;
}

const DAY_LETTERS = ["", "L", "M", "M", "J", "V", "S", "D"];

/** «L–V 09:00–18:00» si los días son seguidos; si no, «L M V 09:00–18:00». */
export const quickScheduleName = ({ weekdays, start, end }: QuickSchedule): string => {
  const days = [...weekdays].sort((a, b) => a - b);
  const consecutive = days.every((d, i) => i === 0 || d === days[i - 1] + 1);
  const label = days.length > 2 && consecutive ? `${DAY_LETTERS[days[0]]}–${DAY_LETTERS[days[days.length - 1]]}` : days.map((d) => DAY_LETTERS[d]).join(" ");
  return `${label} ${start}–${end}`;
};

const slug = (value: string) =>
  value.trim().split(/\s+/)[0].normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase().replace(/[^a-z0-9]/g, "");

/**
 * Configuración inicial del cliente: los catálogos que cada empresa define a su
 * medida (departamentos y puestos), el día en que corta su semana y cómo checa su personal. Cada alta se guarda
 * al momento, así que el asistente se puede dejar y retomar sin perder nada.
 */
export const useClientSetup = () => {
  const dispatch = useDispatch<AppDispatch>();
  const [departments, setDepartments] = useState<Department[]>([]);
  const [positions, setPositions] = useState<PayrollPosition[]>([]);
  const [lunchPunch, setLunchPunch] = useState(true);
  const [companyMeal, setCompanyMeal] = useState(0);
  const [weekStartDay, setWeekStartDay] = useState(1);
  const [schedules, setSchedules] = useState<Schedule[]>([]);
  const [people, setPeople] = useState<CreatedAccess[]>([]);
  const [loading, setLoading] = useState(true);
  const todayKey = useTenantTodayKey();
  const tenantSlug = useSelector((s: RootState) => s.auth.user?.tenant?.slug) ?? getSelectedTenant()?.slug ?? null;
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    Promise.all([departmentsApi.list(), payrollApi.positions(), nomApi.getConfig(), scheduleApi.list()])
      .then(([depts, rows, config, list]) => {
        setSchedules(list.filter((s) => s.active));
        setDepartments(depts.filter((d) => d.active));
        setPositions(rows.filter((p) => p.active));
        setLunchPunch(config.lunchPunchEnabled ?? true);
        setCompanyMeal(config.attendanceDefaults?.mealBreakMin ?? 0);
        setWeekStartDay(config.weekStartDay);
      })
      .catch((cause) => setError(errorMessage(cause, "No se pudo cargar la configuración.")))
      .finally(() => setLoading(false));
  }, []);

  const run = async (action: () => Promise<void>, fallback: string): Promise<boolean> => {
    setBusy(true);
    setError(null);
    try {
      await action();
      return true;
    } catch (cause) {
      setError(errorMessage(cause, fallback));
      return false;
    } finally {
      setBusy(false);
    }
  };

  const addDepartment = (name: string) =>
    run(async () => {
      const created = await departmentsApi.create({ name });
      setDepartments((list) => [...list.filter((d) => d.id !== created.id), created]);
    }, "No se pudo agregar el departamento.");

  const addPosition = (name: string, dailySalary: number | null) =>
    run(async () => {
      const created = await payrollApi.createPosition({ name, dailySalary });
      setPositions((list) => [...list.filter((p) => p.id !== created.id), created]);
    }, "No se pudo agregar el puesto.");

  const saveLunchPunch = (enabled: boolean) =>
    run(async () => {
      await nomApi.updateConfig({ lunchPunchEnabled: enabled });
      setLunchPunch(enabled);
      await dispatch(meThunk()).unwrap().catch(() => undefined);
    }, "No se pudo guardar cómo checa tu personal.");

  /** Sin checada de comida, todos los horarios descuentan esta comida fija (el API la aplica a cada horario). */
  const saveCompanyMeal = (minutes: number) =>
    run(async () => {
      await nomApi.updateConfig({ defaultMealBreakMin: minutes });
      setCompanyMeal(minutes);
      setSchedules((list) => list.map((s) => ({ ...s, mealBreakMin: minutes })));
    }, "No se pudo guardar la comida de tu empresa.");

  const saveWeekStartDay = (day: number) =>
    run(async () => {
      await nomApi.updateConfig({ weekStartDay: day });
      setWeekStartDay(day);
      await dispatch(meThunk()).unwrap().catch(() => undefined);
    }, "No se pudo guardar el día en que empieza tu semana.");

  const addSchedule = (input: QuickSchedule) =>
    run(async () => {
      const days: ScheduleDayInput[] = [1, 2, 3, 4, 5, 6, 7].map((weekday) =>
        input.weekdays.includes(weekday) ? { weekday, startTime: input.start, endTime: input.end } : { weekday, restDay: true }
      );
      const created = await scheduleApi.create({ name: quickScheduleName(input), mealBreakMin: input.mealMin, days });
      setSchedules((list) => [...list.filter((s) => s.id !== created.id), created]);
    }, "No se pudo crear el horario.");

  /** Alta rápida como Personal, con contraseña provisional y, si se eligió, su horario desde hoy. */
  const addPerson = async (input: QuickPerson): Promise<CreatedAccess | null> => {
    let access: CreatedAccess | null = null;
    await run(async () => {
      const password = generatePassword();
      const base = `${slug(input.name)}.${slug(input.paternalSurname)}`;
      const body = {
        password,
        name: input.name.trim(),
        paternalSurname: input.paternalSurname.trim(),
        role: "CLIENT_STAFF",
        employeeNumber: input.employeeNumber.trim(),
        departmentId: input.departmentId || undefined,
        jobTitle: input.jobTitle || undefined,
      };
      const create = (username: string) => usersApi.create({ ...body, username });
      const created = await create(base).catch((cause: { code?: string }) => {
        if (cause?.code !== "USERNAME_TAKEN") throw cause;
        return create(`${base}${slug(input.employeeNumber)}`);
      });
      if (input.scheduleId) await scheduleApi.assign({ scheduleId: input.scheduleId, userIds: [created.id], from: todayKey });
      access = {
        name: `${body.name} ${body.paternalSurname}`,
        username: created.username,
        password,
        loginUrl: tenantSlug ? tenantLoginUrl(tenantSlug) : null,
      };
      setPeople((list) => [...list, access!]);
    }, "No se pudo dar de alta a la persona.");
    return access;
  };

  return {
    departments,
    schedules,
    people,
    addSchedule,
    addPerson,
    positions,
    lunchPunch,
    companyMeal,
    saveCompanyMeal,
    weekStartDay,
    loading,
    busy,
    error,
    setError,
    addDepartment,
    addPosition,
    saveLunchPunch,
    saveWeekStartDay,
  };
};
