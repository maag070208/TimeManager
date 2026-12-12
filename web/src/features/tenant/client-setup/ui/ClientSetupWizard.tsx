import { useState, type FormEvent, type ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { useSelector } from "react-redux";
import type { RootState } from "@app/store";
import type { TicAnim } from "@shared/ui/tic";
import { TicCoach } from "@shared/ui/tic-coach";
import { ITAlert, ITButton, ITCard, ITInput, ITText, ITTimePicker } from "@axzydev/axzy_ui_system";
import { LuArrowLeft, LuArrowRight, LuBriefcase, LuBuilding2, LuCalendarClock, LuCalendarDays, LuCircleCheck, LuClock3, LuPlus, LuUserPlus } from "react-icons/lu";
import { useNavigate } from "react-router-dom";
import { ContentSkeleton } from "@shared/ui/content-skeleton";
import { CreatedAccessCard, type CreatedAccess } from "@shared/ui/access-card";
import { ITSearchSelect } from "@shared/ui/it-search-select";
import { quickScheduleName, useClientSetup } from "../model/useClientSetup";

type StepId = "departments" | "positions" | "week" | "punch" | "schedules" | "person" | "done";

const STEPS: Array<{ id: StepId; label: string; icon: ReactNode }> = [
  { id: "departments", label: "Departamentos", icon: <LuBuilding2 size={14} /> },
  { id: "positions", label: "Puestos", icon: <LuBriefcase size={14} /> },
  { id: "week", label: "Semana", icon: <LuCalendarDays size={14} /> },
  { id: "punch", label: "Checada", icon: <LuClock3 size={14} /> },
  { id: "schedules", label: "Horarios", icon: <LuCalendarClock size={14} /> },
  { id: "person", label: "Personal", icon: <LuUserPlus size={14} /> },
  { id: "done", label: "Listo", icon: <LuCircleCheck size={14} /> },
];

/** Cómo se ve Tic en cada paso. */
const STEP_ANIM: Record<StepId, TicAnim> = {
  departments: "point",
  positions: "work",
  week: "think",
  punch: "idea",
  schedules: "assigned",
  person: "wave",
  done: "dance",
};

/** Orden de `Date.getDay()`: domingo = 0. Se muestran de lunes a domingo. */
const DAYS = ["Domingo", "Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado"];
const WEEK_ORDER = [1, 2, 3, 4, 5, 6, 0];

/** Semana que contiene hoy, empezando en `startDay`: «lunes 7 a domingo 13 de diciembre». */
const weekPreview = (startDay: number) => {
  const today = new Date();
  const start = new Date(today);
  start.setDate(today.getDate() - ((today.getDay() - startDay + 7) % 7));
  const end = new Date(start);
  end.setDate(start.getDate() + 6);
  const day = (d: Date) => d.toLocaleDateString("es-MX", { weekday: "long", day: "numeric" });
  return `${day(start)} a ${day(end)} de ${end.toLocaleDateString("es-MX", { month: "long" })}`;
};

/** Lunes = 1 … Domingo = 7 (mismo `weekday` que la API). */
const SCHEDULE_DAYS = [
  { value: 1, label: "Lun" },
  { value: 2, label: "Mar" },
  { value: 3, label: "Mié" },
  { value: 4, label: "Jue" },
  { value: 5, label: "Vie" },
  { value: 6, label: "Sáb" },
  { value: 7, label: "Dom" },
];
const TIME = /^([01]\d|2[0-3]):[0-5]\d$/;
const EMPTY_PERSON = { name: "", paternalSurname: "", employeeNumber: "", departmentId: "", jobTitle: "", scheduleId: "" };

const money = (value: number) => value.toLocaleString("es-MX", { style: "currency", currency: "MXN" });

function Chips({ items, empty }: { items: Array<{ id: string; label: string }>; empty: string }) {
  if (items.length === 0) return <ITText className="!text-[12px] !text-slate-500">{empty}</ITText>;
  return (
    <ul className="flex flex-wrap gap-1.5" aria-label="Agregados">
      {items.map((item) => (
        <li key={item.id} className="rounded-full bg-slate-100 px-3 py-1 text-[12px] font-semibold text-slate-700">
          {item.label}
        </li>
      ))}
    </ul>
  );
}

/** Asistente de configuración inicial del cliente (departamentos, puestos, semana y checada). */
export default function ClientSetupWizard({ onFinish }: { onFinish: () => void }) {
  const navigate = useNavigate();
  const fx = useClientSetup();
  const { t } = useTranslation("tic");
  const firstName = useSelector((s: RootState) => s.auth.user?.name)?.trim().split(/\s+/)[0];
  const [welcome, setWelcome] = useState(true);
  const [step, setStep] = useState<StepId>("departments");
  const [reaction, setReaction] = useState<{ anim: TicAnim; text: string } | null>(null);
  const react = (ok: boolean, anim: TicAnim, text: string) =>
    setReaction(ok ? { anim, text } : { anim: "err", text: t("setup.reactions.error") });
  const [deptName, setDeptName] = useState("");
  const [positionName, setPositionName] = useState("");
  const [positionSalary, setPositionSalary] = useState("");
  const index = STEPS.findIndex((s) => s.id === step);
  const salary = positionSalary.trim() === "" ? null : Number(positionSalary);
  const salaryInvalid = salary !== null && !(salary > 0);
  const [weekdays, setWeekdays] = useState<number[]>([1, 2, 3, 4, 5]);
  const [start, setStart] = useState("09:00");
  const [end, setEnd] = useState("18:00");
  const [mealMin, setMealMin] = useState(60);
  const scheduleInvalid = weekdays.length === 0 || !TIME.test(start) || !TIME.test(end) || start === end;
  const [person, setPerson] = useState(EMPTY_PERSON);
  const [access, setAccess] = useState<CreatedAccess | null>(null);
  const personInvalid = !person.name.trim() || !person.paternalSurname.trim() || !person.employeeNumber.trim();

  const personTouched = Object.values(person).some((value) => value.trim() !== "");

  const saveDepartment = async () => {
    const name = deptName.trim();
    const ok = await fx.addDepartment(name);
    if (ok) setDeptName("");
    react(ok, "success", t("setup.reactions.department", { name, count: fx.departments.length + 1 }));
    return ok;
  };

  const addDepartment = async (event: FormEvent) => {
    event.preventDefault();
    if (deptName.trim()) await saveDepartment();
  };

  const savePosition = async () => {
    const name = positionName.trim();
    const ok = await fx.addPosition(name, salary);
    if (ok) {
      setPositionName("");
      setPositionSalary("");
    }
    react(ok, "success", t("setup.reactions.position", { name, count: fx.positions.length + 1 }));
    return ok;
  };

  const addPosition = async (event: FormEvent) => {
    event.preventDefault();
    if (positionName.trim() && !salaryInvalid) await savePosition();
  };

  const addSchedule = async (event: FormEvent) => {
    event.preventDefault();
    if (scheduleInvalid) return;
    const input = { weekdays, start, end, mealMin };
    react(await fx.addSchedule(input), "success", t("setup.reactions.schedule", { name: quickScheduleName(input) }));
  };

  const personScheduleId = person.scheduleId || (fx.schedules.length === 1 ? fx.schedules[0].id : "");

  const savePerson = async () => {
    const created = await fx.addPerson({ ...person, scheduleId: personScheduleId });
    if (created) {
      setAccess(created);
      setPerson({ ...EMPTY_PERSON, scheduleId: personScheduleId });
    }
    react(!!created, "dance", t("setup.reactions.person", { name: created?.name ?? "" }));
  };

  const addPerson = async (event: FormEvent) => {
    event.preventDefault();
    if (!personInvalid) await savePerson();
  };

  /**
   * Lo que quedó escrito en el paso se guarda antes de salir de él (Continuar, Atrás, la barra de pasos o
   * Terminar después). Una persona se da de alta y el paso se queda para mostrar sus accesos.
   */
  const keepPending = async (): Promise<boolean> => {
    if (step === "departments" && deptName.trim()) return saveDepartment();
    if (step === "positions" && positionName.trim()) {
      if (salaryInvalid) return false;
      return savePosition();
    }
    if (step === "person" && !access && personTouched) {
      if (personInvalid) {
        fx.setError("Para dar de alta a la persona falta nombre, apellido paterno o número de empleado. Complétalos o borra lo que escribiste.");
        return false;
      }
      await savePerson();
      return false;
    }
    return true;
  };

  const go = async (id: StepId) => {
    if (id === step || fx.busy) return;
    if (!(await keepPending())) return;
    setReaction(null);
    setStep(id);
  };

  const finishLater = async () => {
    if (await keepPending()) onFinish();
  };

  const next = () => go(STEPS[Math.min(index + 1, STEPS.length - 1)].id);

  if (fx.loading) return <ContentSkeleton />;

  if (welcome) {
    return (
      <div className="mx-auto flex w-full max-w-3xl flex-col gap-4 pt-4">
        <TicCoach
          anim="wave"
          size={128}
          title={t("setup.welcome.title", { name: firstName ? `, ${firstName}` : "" })}
          text={t("setup.welcome.text")}
        >
          <div className="flex flex-wrap gap-2">
            <ITButton variant="filled" color="primary" onClick={() => setWelcome(false)}>
              <span className="flex items-center gap-1">{t("setup.welcome.start")} <LuArrowRight size={14} /></span>
            </ITButton>
            <ITButton variant="text" color="secondary" onClick={onFinish}>{t("setup.welcome.later")}</ITButton>
          </div>
        </TicCoach>
      </div>
    );
  }

  return (
    <div className="mx-auto flex w-full max-w-3xl flex-col gap-4">
      <TicCoach
        key={step}
        anim={reaction?.anim ?? STEP_ANIM[step]}
        title={t(`setup.steps.${step}.title`)}
        text={reaction?.text ?? t(`setup.steps.${step}.text`)}
        progress={t("setup.progress", { step: index + 1, total: STEPS.length })}
      />
      <ol className="flex flex-wrap gap-2" aria-label="Pasos">
        {STEPS.map((s, i) => (
          <li key={s.id}>
            <button
              type="button"
              onClick={() => go(s.id)}
              aria-current={s.id === step ? "step" : undefined}
              className={`flex items-center gap-2 rounded-xl border px-3 py-2 text-left text-[12px] font-semibold transition ${
                s.id === step
                  ? "border-slate-800 bg-white text-slate-900 shadow-sm"
                  : i < index
                    ? "border-emerald-200 bg-emerald-50 text-emerald-700"
                    : "border-slate-200 bg-slate-50 text-slate-500"
              }`}
            >
              <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-white/80 text-[11px] ring-1 ring-current">{i + 1}</span>
              <span className="flex items-center gap-1 truncate">{s.icon} {s.label}</span>
            </button>
          </li>
        ))}
      </ol>

      {fx.error && (
        <ITAlert variant="error" dismissible onDismiss={() => fx.setError(null)}>
          {fx.error}
        </ITAlert>
      )}

      <ITCard contentClassName="!p-6">
        {step === "departments" && (
          <section className="flex flex-col gap-4">
            <div>
              <ITText as="h2" className="!text-[18px] font-extrabold !text-slate-900">¿En qué áreas se divide tu empresa?</ITText>
              <ITText className="!text-[13px] !text-slate-500">Por ejemplo Almacén, Ventas o Cocina. Cada persona se asigna a uno; sirven para filtrar asistencia y reportes.</ITText>
            </div>
            <form onSubmit={addDepartment} className="flex items-end gap-2">
              <div className="flex-1">
                <ITInput name="setupDepartment" label="Departamento" placeholder="ej. Almacén" value={deptName} onChange={(e) => setDeptName(e.target.value)} />
              </div>
              <ITButton type="submit" variant="outlined" color="secondary" disabled={!deptName.trim() || fx.busy}>
                <span className="flex items-center gap-1"><LuPlus size={14} /> Agregar</span>
              </ITButton>
            </form>
            <Chips items={fx.departments.map((d) => ({ id: d.id, label: d.name }))} empty="Todavía no hay departamentos." />
          </section>
        )}

        {step === "positions" && (
          <section className="flex flex-col gap-4">
            <div>
              <ITText as="h2" className="!text-[18px] font-extrabold !text-slate-900">¿Qué puestos tiene tu personal?</ITText>
              <ITText className="!text-[13px] !text-slate-500">Por ejemplo Almacenista o Cajero. El salario diario es opcional: si lo escribes, la pre-nómina lo usa.</ITText>
            </div>
            <form onSubmit={addPosition} className="flex flex-wrap items-end gap-2">
              <div className="min-w-[12rem] flex-1">
                <ITInput name="setupPosition" label="Puesto" placeholder="ej. Almacenista" value={positionName} onChange={(e) => setPositionName(e.target.value)} />
              </div>
              <div className="w-40">
                <ITInput
                  name="setupSalary"
                  label="Salario diario (opcional)"
                  type="number"
                  placeholder="ej. 350"
                  value={positionSalary}
                  onChange={(e) => setPositionSalary(String(e.target.value ?? ""))}
                  error={salaryInvalid ? "Debe ser mayor a 0" : undefined}
                />
              </div>
              <ITButton type="submit" variant="outlined" color="secondary" disabled={!positionName.trim() || salaryInvalid || fx.busy}>
                <span className="flex items-center gap-1"><LuPlus size={14} /> Agregar</span>
              </ITButton>
            </form>
            <Chips
              items={fx.positions.map((p) => ({ id: p.id, label: p.dailySalary ? `${p.name} · ${money(p.dailySalary)}` : p.name }))}
              empty="Todavía no hay puestos."
            />
          </section>
        )}

        {step === "week" && (
          <section className="flex flex-col gap-4">
            <div>
              <ITText as="h2" className="!text-[18px] font-extrabold !text-slate-900">¿Qué día empieza tu semana de nómina?</ITText>
              <ITText className="!text-[13px] !text-slate-500">Con este día se cortan la pre-nómina, el tiempo extra y los cierres. Lo puedes cambiar en Configuración general.</ITText>
            </div>
            <div className="flex flex-wrap gap-2" role="radiogroup" aria-label="Inicio de semana">
              {WEEK_ORDER.map((value) => (
                <button
                  key={value}
                  type="button"
                  role="radio"
                  aria-checked={fx.weekStartDay === value}
                  onClick={() =>
                    void fx.saveWeekStartDay(value).then((ok) => react(ok, "ok", t("setup.reactions.week", { day: DAYS[value].toLowerCase() })))
                  }
                  disabled={fx.busy}
                  className={`rounded-xl border px-4 py-2.5 text-[13px] font-bold transition ${
                    fx.weekStartDay === value ? "border-emerald-600 bg-emerald-600 text-white shadow-sm" : "border-slate-200 bg-white text-slate-700 hover:border-slate-400"
                  }`}
                >
                  {DAYS[value]}
                </button>
              ))}
            </div>
            <ITText className="!text-[12.5px] !text-slate-600">Tu semana quedaría: {weekPreview(fx.weekStartDay)}.</ITText>
          </section>
        )}

        {step === "punch" && (
          <section className="flex flex-col gap-4">
            <div>
              <ITText as="h2" className="!text-[18px] font-extrabold !text-slate-900">¿Cómo checa tu personal en la web?</ITText>
              <ITText className="!text-[13px] !text-slate-500">Lo puedes cambiar cuando quieras en Configuración del sistema.</ITText>
            </div>
            <div className="grid gap-2 sm:grid-cols-2" role="radiogroup" aria-label="Checada web">
              {[
                { value: false, title: "Solo entrada y salida", text: "Dos checadas al día." },
                { value: true, title: "Con salida a comer", text: "Entrada, salida a comer, regreso y salida. La comida sigue siendo opcional." },
              ].map((option) => (
                <button
                  key={String(option.value)}
                  type="button"
                  role="radio"
                  aria-checked={fx.lunchPunch === option.value}
                  onClick={() =>
                    void fx.saveLunchPunch(option.value).then((ok) => react(ok, "ok", t("setup.reactions.punch", { option: option.title.toLowerCase() })))
                  }
                  disabled={fx.busy}
                  className={`rounded-xl border p-4 text-left transition ${fx.lunchPunch === option.value ? "border-slate-800 bg-white shadow-sm" : "border-slate-200 bg-slate-50 hover:bg-white"}`}
                >
                  <span className="block text-[13px] font-bold text-slate-900">{option.title}</span>
                  <span className="mt-1 block text-[12px] text-slate-500">{option.text}</span>
                </button>
              ))}
            </div>
          </section>
        )}

        {step === "schedules" && (
          <section className="flex flex-col gap-4">
            <div>
              <ITText as="h2" className="!text-[18px] font-extrabold !text-slate-900">¿En qué horario trabaja tu personal?</ITText>
              <ITText className="!text-[13px] !text-slate-500">
                Con el horario se calculan retardos, faltas y tiempo extra. Aquí creas los más comunes; tolerancias y horarios por día se ajustan después en Horarios. Si no sabes todavía, sáltalo.
              </ITText>
            </div>
            <form onSubmit={addSchedule} className="flex flex-col gap-3">
              <div className="flex flex-wrap gap-1.5" role="group" aria-label="Días que trabaja">
                {SCHEDULE_DAYS.map((day) => {
                  const on = weekdays.includes(day.value);
                  return (
                    <button
                      key={day.value}
                      type="button"
                      aria-pressed={on}
                      onClick={() => setWeekdays((list) => (on ? list.filter((d) => d !== day.value) : [...list, day.value]))}
                      className={`rounded-xl border px-3 py-2 text-[12.5px] font-bold transition ${on ? "border-emerald-600 bg-emerald-600 text-white" : "border-slate-200 bg-white text-slate-600 hover:border-slate-400"}`}
                    >
                      {day.label}
                    </button>
                  );
                })}
              </div>
              <div className="flex flex-wrap items-end gap-2">
                <div className="w-32">
                  <ITTimePicker name="setupStart" label="Entrada" value={start} onChange={(e) => setStart(e.target.value)} />
                </div>
                <div className="w-32">
                  <ITTimePicker name="setupEnd" label="Salida" value={end} onChange={(e) => setEnd(e.target.value)} />
                </div>
                <div className="w-40">
                  <ITSearchSelect
                    name="setupMeal"
                    label={fx.lunchPunch ? "Comida" : "Comida fija (toda la empresa)"}
                    options={[
                      { value: "0", label: "Sin comida" },
                      { value: "30", label: "30 min" },
                      { value: "60", label: "1 hora" },
                    ]}
                    value={String(fx.lunchPunch ? mealMin : fx.companyMeal)}
                    onChange={(e) => (fx.lunchPunch ? setMealMin(Number(e.target.value) || 0) : void fx.saveCompanyMeal(Number(e.target.value) || 0))}
                  />
                </div>
                <ITButton type="submit" variant="outlined" color="secondary" disabled={scheduleInvalid || fx.busy}>
                  <span className="flex items-center gap-1"><LuPlus size={14} /> Crear {scheduleInvalid ? "horario" : quickScheduleName({ weekdays, start, end, mealMin })}</span>
                </ITButton>
              </div>
            </form>
            <Chips items={fx.schedules.map((s) => ({ id: s.id, label: s.name }))} empty="Todavía no hay horarios." />
          </section>
        )}

        {step === "person" && (
          <section className="flex flex-col gap-4">
            {access ? (
              <CreatedAccessCard
                access={access}
                onAnother={() => setAccess(null)}
                onDone={next}
                doneLabel="Continuar"
              />
            ) : (
              <>
                <div>
                  <ITText as="h2" className="!text-[18px] font-extrabold !text-slate-900">Da de alta a tu primera persona</ITText>
                  <ITText className="!text-[13px] !text-slate-500">
                    Solo lo básico: te doy sus accesos para que se los compartas. Documentos y demás datos van en su expediente. También lo puedes hacer después en Personal.
                  </ITText>
                </div>
                <form onSubmit={addPerson} className="grid gap-3 sm:grid-cols-3">
                  <ITInput name="setupPersonName" label="Nombre" required value={person.name} onChange={(e) => setPerson((p) => ({ ...p, name: e.target.value }))} />
                  <ITInput name="setupPersonSurname" label="Apellido paterno" required value={person.paternalSurname} onChange={(e) => setPerson((p) => ({ ...p, paternalSurname: e.target.value }))} />
                  <ITInput name="setupPersonNumber" label="No. empleado" required value={person.employeeNumber} onChange={(e) => setPerson((p) => ({ ...p, employeeNumber: e.target.value }))} />
                  <ITSearchSelect
                    name="setupPersonDepartment"
                    label="Departamento"
                    options={fx.departments.map((d) => ({ value: d.id, label: d.name }))}
                    value={person.departmentId}
                    onChange={(e) => setPerson((p) => ({ ...p, departmentId: e.target.value }))}
                  />
                  <ITSearchSelect
                    name="setupPersonPosition"
                    label="Puesto"
                    options={fx.positions.map((p) => ({ value: p.name, label: p.name }))}
                    value={person.jobTitle}
                    onChange={(e) => setPerson((p) => ({ ...p, jobTitle: e.target.value }))}
                  />
                  <ITSearchSelect
                    name="setupPersonSchedule"
                    label="Horario"
                    options={fx.schedules.map((s) => ({ value: s.id, label: s.name }))}
                    value={personScheduleId}
                    onChange={(e) => setPerson((p) => ({ ...p, scheduleId: e.target.value }))}
                  />
                  {!personScheduleId && fx.schedules.length > 0 && (
                    <ITText className="sm:col-span-3 !text-[11.5px] font-semibold !text-amber-700">
                      Sin horario no se le marcan retardos, faltas ni horas extra.
                    </ITText>
                  )}
                  <div className="sm:col-span-3">
                    <ITButton type="submit" variant="outlined" color="secondary" disabled={personInvalid || fx.busy}>
                      <span className="flex items-center gap-1"><LuUserPlus size={14} /> Dar de alta</span>
                    </ITButton>
                  </div>
                </form>
                <Chips items={fx.people.map((p) => ({ id: p.username, label: p.name }))} empty="Todavía no das de alta a nadie aquí." />
              </>
            )}
          </section>
        )}

        {step === "done" && (
          <section className="flex flex-col gap-4">
            <div>
              <ITText as="h2" className="!text-[18px] font-extrabold !text-slate-900">Tu empresa ya tiene su base</ITText>
              <ITText className="!text-[13px] !text-slate-500">
                {fx.departments.length} departamentos, {fx.positions.length} puestos, {fx.schedules.length} horarios y {fx.people.length} personas dadas de alta aquí. Lo que falte lo agregas cuando quieras: Tic te guía en cada pantalla.
              </ITText>
            </div>
            <div className="flex flex-wrap gap-2">
              <ITButton variant="filled" color="primary" onClick={() => navigate("/employees/new")}>Dar de alta personal</ITButton>
              <ITButton variant="outlined" color="secondary" onClick={() => navigate("/schedules/assign")}>Asignar horarios</ITButton>
              <ITButton variant="text" color="secondary" onClick={onFinish}>Ir al inicio</ITButton>
            </div>
          </section>
        )}
      </ITCard>

      {step !== "done" && (
        <div className="flex items-center justify-between gap-2">
          <ITButton variant="text" color="secondary" onClick={finishLater} disabled={fx.busy}>Terminar después</ITButton>
          <div className="flex gap-2">
            {index > 0 && (
              <ITButton variant="outlined" color="secondary" onClick={() => go(STEPS[index - 1].id)}>
                <span className="flex items-center gap-1"><LuArrowLeft size={14} /> Atrás</span>
              </ITButton>
            )}
            <ITButton variant="filled" color="primary" onClick={next} disabled={fx.busy}>
              <span className="flex items-center gap-1">{step === "schedules" && fx.schedules.length === 0 ? "Saltar" : "Continuar"} <LuArrowRight size={14} /></span>
            </ITButton>
          </div>
        </div>
      )}
    </div>
  );
}
