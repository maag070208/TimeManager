import { useEffect, useState } from "react";
import { useDispatch } from "react-redux";
import type { AppDispatch } from "@app/store";
import { departmentsApi, type Department } from "@entities/department";
import { payrollApi, type PayrollPosition } from "@entities/payroll";
import { nomApi } from "@entities/nom";
import { meThunk } from "@entities/user";
import { errorMessage } from "@shared/api/errors";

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
  const [weekStartDay, setWeekStartDay] = useState(1);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    Promise.all([departmentsApi.list(), payrollApi.positions(), nomApi.getConfig()])
      .then(([depts, rows, config]) => {
        setDepartments(depts.filter((d) => d.active));
        setPositions(rows.filter((p) => p.active));
        setLunchPunch(config.lunchPunchEnabled ?? true);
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

  const saveWeekStartDay = (day: number) =>
    run(async () => {
      await nomApi.updateConfig({ weekStartDay: day });
      setWeekStartDay(day);
      await dispatch(meThunk()).unwrap().catch(() => undefined);
    }, "No se pudo guardar el día en que empieza tu semana.");

  return {
    departments,
    positions,
    lunchPunch,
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
