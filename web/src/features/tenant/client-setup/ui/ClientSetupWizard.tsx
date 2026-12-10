import { useState, type FormEvent, type ReactNode } from "react";
import { ITAlert, ITButton, ITCard, ITInput, ITText } from "@axzydev/axzy_ui_system";
import { LuArrowLeft, LuArrowRight, LuBriefcase, LuBuilding2, LuCalendarDays, LuCircleCheck, LuClock3, LuPlus } from "react-icons/lu";
import { useNavigate } from "react-router-dom";
import { ContentSkeleton } from "@shared/ui/content-skeleton";
import { useClientSetup } from "../model/useClientSetup";

type StepId = "departments" | "positions" | "week" | "punch" | "done";

const STEPS: Array<{ id: StepId; label: string; icon: ReactNode }> = [
  { id: "departments", label: "Departamentos", icon: <LuBuilding2 size={14} /> },
  { id: "positions", label: "Puestos", icon: <LuBriefcase size={14} /> },
  { id: "week", label: "Semana", icon: <LuCalendarDays size={14} /> },
  { id: "punch", label: "Checada", icon: <LuClock3 size={14} /> },
  { id: "done", label: "Listo", icon: <LuCircleCheck size={14} /> },
];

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
  const [step, setStep] = useState<StepId>("departments");
  const [deptName, setDeptName] = useState("");
  const [positionName, setPositionName] = useState("");
  const [positionSalary, setPositionSalary] = useState("");
  const index = STEPS.findIndex((s) => s.id === step);
  const salary = positionSalary.trim() === "" ? null : Number(positionSalary);
  const salaryInvalid = salary !== null && !(salary > 0);

  const addDepartment = async (event: FormEvent) => {
    event.preventDefault();
    const name = deptName.trim();
    if (name && (await fx.addDepartment(name))) setDeptName("");
  };

  const addPosition = async (event: FormEvent) => {
    event.preventDefault();
    const name = positionName.trim();
    if (!name || salaryInvalid) return;
    if (await fx.addPosition(name, salary)) {
      setPositionName("");
      setPositionSalary("");
    }
  };

  const next = () => setStep(STEPS[Math.min(index + 1, STEPS.length - 1)].id);

  if (fx.loading) return <ContentSkeleton />;

  return (
    <div className="mx-auto flex w-full max-w-3xl flex-col gap-4">
      <ol className="grid grid-cols-2 gap-2 sm:grid-cols-5" aria-label="Pasos">
        {STEPS.map((s, i) => (
          <li key={s.id}>
            <button
              type="button"
              onClick={() => setStep(s.id)}
              aria-current={s.id === step ? "step" : undefined}
              className={`flex w-full items-center gap-2 rounded-xl border px-3 py-2 text-left text-[12px] font-semibold transition ${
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
                  onChange={(e) => setPositionSalary(e.target.value)}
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
                  onClick={() => void fx.saveWeekStartDay(value)}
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
                  onClick={() => void fx.saveLunchPunch(option.value)}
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

        {step === "done" && (
          <section className="flex flex-col gap-4">
            <div>
              <ITText as="h2" className="!text-[18px] font-extrabold !text-slate-900">Tu empresa ya tiene su base</ITText>
              <ITText className="!text-[13px] !text-slate-500">
                {fx.departments.length} departamentos y {fx.positions.length} puestos. Lo que sigue: dar de alta a tu personal y crear sus horarios.
              </ITText>
            </div>
            <div className="flex flex-wrap gap-2">
              <ITButton variant="filled" color="primary" onClick={() => navigate("/employees/new")}>Dar de alta personal</ITButton>
              <ITButton variant="outlined" color="secondary" onClick={() => navigate("/schedules/new")}>Crear un horario</ITButton>
              <ITButton variant="text" color="secondary" onClick={onFinish}>Ir al inicio</ITButton>
            </div>
          </section>
        )}
      </ITCard>

      {step !== "done" && (
        <div className="flex items-center justify-between gap-2">
          <ITButton variant="text" color="secondary" onClick={onFinish}>Terminar después</ITButton>
          <div className="flex gap-2">
            {index > 0 && (
              <ITButton variant="outlined" color="secondary" onClick={() => setStep(STEPS[index - 1].id)}>
                <span className="flex items-center gap-1"><LuArrowLeft size={14} /> Atrás</span>
              </ITButton>
            )}
            <ITButton variant="filled" color="primary" onClick={next} disabled={fx.busy}>
              <span className="flex items-center gap-1">Continuar <LuArrowRight size={14} /></span>
            </ITButton>
          </div>
        </div>
      )}
    </div>
  );
}
