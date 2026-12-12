import { useRef, useState } from "react";
import { ITButton, ITCheckbox, ITDatePicker, ITInput, ITTextarea } from "@axzydev/axzy_ui_system";
import { LuCalendarRange, LuFileText, LuPaperclip, LuPlus, LuUsers, LuX } from "react-icons/lu";
import { GROUP_AGREEMENT_KIND_LABEL as KIND_LABEL, nomApi, type GroupAgreement, type GroupAgreementKind } from "@entities/nom";
import { openBlob } from "@shared/lib/openBlob";
import type { Schedule } from "@entities/schedule";
import { ITSearchSelect } from "@shared/ui/it-search-select";
import { TicState } from "@shared/ui/tic";
import { errorMessage } from "@shared/api/errors";
import { SolidAction, TopicGuide } from "./agreements-parts";

const COLOR = "#0284c7";
const MIN_SUMMARY = 20;


/** Hoy en la fecha local de quien usa la pantalla (no en UTC: de noche en México ya sería mañana). */
const todayKey = () => {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
};
const dayOf = (iso: string) => new Date(iso).toLocaleDateString(undefined, { dateStyle: "medium", timeZone: "UTC" });
const toLocal = (value: string): Date | null => {
  if (!value) return null;
  const [year, month, day] = value.split("-").map(Number);
  return year && month && day ? new Date(year, month - 1, day) : null;
};
const toKey = (value: Date) =>
  `${value.getFullYear()}-${String(value.getMonth() + 1).padStart(2, "0")}-${String(value.getDate()).padStart(2, "0")}`;
const isActive = (row: GroupAgreement) => !row.effectiveTo || row.effectiveTo.slice(0, 10) >= todayKey();

const emptyForm = () => ({
  kind: "REGLAMENTO_INTERIOR" as GroupAgreementKind,
  title: "",
  summary: "",
  reference: "",
  scheduleIds: [] as string[],
  effectiveFrom: todayKey(),
  effectiveTo: "",
  distributesHours: false,
  mealCountsAsWorked: false,
});


interface Props {
  agreements: GroupAgreement[];
  schedules: Schedule[];
  onSaved: (message: string) => void;
  onError: (message: string) => void;
}

/**
 * Acuerdos de grupo (reglamento interior, contrato colectivo o convenio con el
 * sindicato): RH los registra con su acta y los liga a horarios. Aplican a
 * quien tenga esos horarios sin que cada persona acepte; si además hay un
 * acuerdo individual, el cálculo toma lo más favorable para la persona.
 */
export default function GroupAgreementsTab({ agreements, schedules, onSaved, onError }: Props) {
  const [form, setForm] = useState<ReturnType<typeof emptyForm> | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const fileFor = useRef<string | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);

  const run = async (key: string, action: () => Promise<unknown>, done: string, fallback: string) => {
    setBusy(key);
    try {
      await action();
      onSaved(done);
      return true;
    } catch (cause) {
      onError(errorMessage(cause, fallback));
      return false;
    } finally {
      setBusy(null);
    }
  };

  const save = async () => {
    if (!form) return;
    const ok = await run(
      "create",
      () =>
        nomApi.createGroupAgreement({
          kind: form.kind,
          title: form.title,
          summary: form.summary,
          reference: form.reference || null,
          scheduleIds: form.scheduleIds,
          effectiveFrom: form.effectiveFrom,
          effectiveTo: form.effectiveTo || null,
          distributesHours: form.distributesHours,
          mealCountsAsWorked: form.mealCountsAsWorked,
        }),
      "Listo. Ya aplica a quien tiene esos horarios; adjunta el acta en su tarjeta.",
      "No se pudo guardar el acuerdo."
    );
    if (ok) setForm(null);
  };

  const toggleSchedule = (id: string) =>
    setForm((prev) =>
      prev && { ...prev, scheduleIds: prev.scheduleIds.includes(id) ? prev.scheduleIds.filter((x) => x !== id) : [...prev.scheduleIds, id] }
    );

  const summaryLength = form?.summary.trim().length ?? 0;
  const canSave = form && form.title.trim().length >= 3 && summaryLength >= MIN_SUMMARY && form.scheduleIds.length > 0 && form.effectiveFrom;
  const sorted = [...agreements].sort((a, b) => Number(isActive(b)) - Number(isActive(a)));

  return (
    <>
      <TopicGuide
        color={COLOR}
        tone="sky"
        title="¿Hay reglas para todo un grupo?"
        note="El reglamento interior o el contrato colectivo fijan horarios y comida para todos los de un turno. No los acepta cada persona: se registran con su acta. Si alguien tiene además un acuerdo propio, se le aplica lo que más le conviene."
        steps={[
          { who: "Tú", text: "registras el documento, a qué horarios aplica y adjuntas el acta.", yours: true },
          { who: "El personal", text: "de esos horarios lo ve en Mi jornada." },
          { who: "Resultado", text: "el cálculo de su jornada ya lo toma en cuenta." },
        ]}
        action={
          !form && (
            <SolidAction color={COLOR} icon={<LuPlus size={18} />} onClick={() => setForm(emptyForm())}>
              Registrar acuerdo de grupo
            </SolidAction>
          )
        }
      />

      {form && (
        <section className="rounded-2xl border border-slate-100 bg-white p-5 shadow-sm">
          <div className="mb-4 flex items-start justify-between gap-3">
            <div>
              <p className="text-[10.5px] font-semibold uppercase tracking-[0.12em] text-slate-500">Nuevo acuerdo de grupo</p>
              <p className="text-[17px] font-extrabold text-slate-900">¿Qué documento y a quién aplica?</p>
            </div>
            <button type="button" onClick={() => setForm(null)} aria-label="Cancelar" className="rounded-full p-1.5 text-slate-400 transition hover:bg-slate-100 hover:text-slate-700">
              <LuX size={16} />
            </button>
          </div>
          <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
            <ITSearchSelect
              name="groupKind"
              label="Tipo de documento"
              value={form.kind}
              onChange={(event) => setForm({ ...form, kind: event.target.value as GroupAgreementKind })}
              options={(Object.keys(KIND_LABEL) as GroupAgreementKind[]).map((value) => ({ value, label: KIND_LABEL[value] }))}
            />
            <ITInput name="groupTitle" label="Nombre" placeholder="Ej.: Reglamento interior 2026" value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} />
            <ITInput name="groupReference" label="Folio o fecha de depósito (opcional)" value={form.reference} onChange={(event) => setForm({ ...form, reference: event.target.value })} />
            <ITDatePicker
              name="groupPeriod"
              label="Vigencia (sin fecha final = indefinida)"
              range
              value={[toLocal(form.effectiveFrom), toLocal(form.effectiveTo)]}
              onChange={(event) => {
                const value = event.target.value;
                if (!Array.isArray(value)) return;
                const [from, to] = value;
                setForm({ ...form, effectiveFrom: from ? toKey(from) : "", effectiveTo: to ? toKey(to) : "" });
              }}
            />
          </div>
          <div className="mt-3">
            <p className="mb-1.5 text-[12px] font-semibold text-slate-600">Horarios a los que aplica</p>
            {schedules.length === 0 ? (
              <p className="text-[12px] text-slate-500">Primero crea un horario en Horarios.</p>
            ) : (
              <div className="flex flex-wrap gap-1.5">
                {schedules.map((schedule) => {
                  const on = form.scheduleIds.includes(schedule.id);
                  return (
                    <button
                      key={schedule.id}
                      type="button"
                      aria-pressed={on}
                      onClick={() => toggleSchedule(schedule.id)}
                      className="rounded-xl border px-3 py-1.5 text-[12.5px] font-bold transition"
                      style={on ? { backgroundColor: COLOR, borderColor: COLOR, color: "#ffffff" } : { backgroundColor: "#ffffff", borderColor: "#e2e8f0", color: "#475569" }}
                    >
                      {schedule.name}
                    </button>
                  );
                })}
              </div>
            )}
          </div>
          <div className="mt-3">
            <ITTextarea
              name="groupSummary"
              label="¿Qué se acordó? El personal leerá este texto"
              placeholder="Ej.: El turno de mostrador trabaja de 9:00 a 19:00 de lunes a viernes y come en su lugar de trabajo."
              value={form.summary}
              rows={3}
              onChange={(value) => setForm({ ...form, summary: value })}
            />
            <p className="mt-1 text-right text-[11px] font-semibold tabular-nums text-slate-500">
              {summaryLength < MIN_SUMMARY ? `${summaryLength}/${MIN_SUMMARY}` : "Listo"}
            </p>
          </div>
          <div className="mt-2 flex flex-col gap-2 rounded-xl bg-slate-50 px-3 py-2.5">
            <ITCheckbox
              name="groupDistributes"
              label="Reparte las horas de la semana: los días largos del horario son jornada, no tiempo extra (art. 59)"
              checked={form.distributesHours}
              onChange={(checked) => setForm({ ...form, distributesHours: checked })}
            />
            <ITCheckbox
              name="groupMealWorked"
              label="No pueden salir a comer: su comida cuenta como trabajada (art. 64)"
              checked={form.mealCountsAsWorked}
              onChange={(checked) => setForm({ ...form, mealCountsAsWorked: checked })}
            />
          </div>
          <div className="mt-4 flex justify-end border-t border-slate-100 pt-4">
            <ITButton variant="filled" color="primary" className="tm-save-button" disabled={busy !== null || !canSave} onClick={() => void save()}>
              Guardar acuerdo
            </ITButton>
          </div>
        </section>
      )}

      <input
        ref={fileInput}
        type="file"
        accept="application/pdf,image/png,image/jpeg,image/webp"
        className="hidden"
        onChange={(event) => {
          const file = event.target.files?.[0];
          const id = fileFor.current;
          event.target.value = "";
          if (!file || !id) return;
          void run(`file-${id}`, () => nomApi.attachGroupAgreementDocument(id, file), "Acta adjunta.", "No se pudo cargar el acta.");
        }}
      />

      {agreements.length === 0 && !form ? (
        <div className="dash-card rounded-2xl border bg-white py-6 shadow-sm" style={{ borderColor: "#eef1f5" }}>
          <TicState kind="empty" size="sm" title="No hay acuerdos de grupo" description="Si tu empresa tiene reglamento interior o contrato colectivo, regístralo aquí con su acta." />
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-3 md:grid-cols-2 xl:grid-cols-3">
          {sorted.map((row) => {
            const active = isActive(row);
            return (
              <article
                key={row.id}
                className="flex flex-col rounded-2xl border bg-white p-4 shadow-sm"
                style={{ borderColor: "#eef1f5", borderLeft: `4px solid ${active ? COLOR : "#cbd5e1"}` }}
              >
                <header className="flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-slate-500">{KIND_LABEL[row.kind]}</p>
                    <p className="truncate text-[14px] font-extrabold text-slate-900">{row.title}</p>
                  </div>
                  <span
                    className="shrink-0 rounded-full px-2 py-0.5 text-[11px] font-bold"
                    style={active ? { backgroundColor: "#e0f2fe", color: "#0369a1" } : { backgroundColor: "#f1f5f9", color: "#64748b" }}
                  >
                    {active ? "Vigente" : "Terminado"}
                  </span>
                </header>
                <p className="mt-2 line-clamp-3 text-[12.5px] leading-relaxed text-slate-600">“{row.summary}”</p>
                <div className="mt-2 flex flex-wrap gap-1">
                  {row.schedules.map((schedule) => (
                    <span key={schedule.id} className="inline-flex items-center gap-1 rounded-full bg-slate-100 px-2 py-0.5 text-[11px] font-semibold text-slate-600">
                      <LuUsers size={11} /> {schedule.name}
                    </span>
                  ))}
                  {row.distributesHours && <span className="rounded-full bg-emerald-50 px-2 py-0.5 text-[11px] font-bold text-emerald-700">Reparte horas</span>}
                  {row.mealCountsAsWorked && <span className="rounded-full bg-amber-50 px-2 py-0.5 text-[11px] font-bold text-amber-700">Comida trabajada</span>}
                </div>
                {row.reference && <p className="mt-2 text-[11.5px] text-slate-500">{row.reference}</p>}
                <footer className="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 pt-3 text-[12px] font-semibold text-slate-600">
                  <span className="inline-flex items-center gap-1.5">
                    <LuCalendarRange size={13} />
                    {dayOf(row.effectiveFrom)} {row.effectiveTo ? `→ ${dayOf(row.effectiveTo)}` : "→ indefinido"}
                  </span>
                  <span className="flex gap-1">
                    {row.hasDocument ? (
                      <ITButton
                        variant="text"
                        color="secondary"
                        size="sm"
                        onClick={() =>
                          void openBlob(() => nomApi.groupAgreementDocument(row.id)).catch((cause) => onError(errorMessage(cause, "No se pudo abrir el acta.")))
                        }
                      >
                        <span className="inline-flex items-center gap-1"><LuFileText size={13} /> Ver acta</span>
                      </ITButton>
                    ) : null}
                    {active && (
                      <ITButton
                        variant="text"
                        color="secondary"
                        size="sm"
                        disabled={busy !== null}
                        onClick={() => {
                          fileFor.current = row.id;
                          fileInput.current?.click();
                        }}
                      >
                        <span className="inline-flex items-center gap-1"><LuPaperclip size={13} /> {row.hasDocument ? "Cambiar acta" : "Adjuntar acta"}</span>
                      </ITButton>
                    )}
                    {active && (
                      <ITButton
                        variant="text"
                        color="secondary"
                        size="sm"
                        disabled={busy !== null}
                        onClick={() => void run(`end-${row.id}`, () => nomApi.endGroupAgreement(row.id, todayKey()), "Terminado: deja de aplicar después de hoy.", "No se pudo terminar el acuerdo.")}
                      >
                        Terminar
                      </ITButton>
                    )}
                  </span>
                </footer>
              </article>
            );
          })}
        </div>
      )}
    </>
  );
}
