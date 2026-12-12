import { useState } from "react";
import { ITButton } from "@axzydev/axzy_ui_system";
import { LuFileText, LuUsers } from "react-icons/lu";
import { GROUP_AGREEMENT_KIND_LABEL, nomApi, type GroupAgreement } from "@entities/nom";
import { openBlob } from "@shared/lib/openBlob";
import { errorMessage } from "@shared/api/errors";
import { dayOf, type PortalCardProps } from "./format";
import { ErrorNote, HeroCard, HeroHeader } from "./shared";

interface Props extends PortalCardProps {
  agreements: GroupAgreement[];
}

/** Acuerdos de grupo de los horarios de la persona: solo informativos, no se aceptan aquí. */
export const GroupAgreementsCard = ({ className, tr, agreements }: Props) => {
  const [error, setError] = useState<string | null>(null);
  return (
  <div className={className}>
    <HeroCard tone="sky">
      <HeroHeader eyebrow={tr("group.eyebrow")} title={tr("group.title")} />
      <p className="mt-1 text-[12.5px] text-slate-600">{tr("group.hint")}</p>
      {error && <div className="mt-2"><ErrorNote>{error}</ErrorNote></div>}
      <ul className="mt-3 flex flex-col gap-2">
        {agreements.map((row) => (
          <li key={row.id} className="rounded-xl bg-white/85 p-3" style={{ border: "1px solid #eef1f5" }}>
            <div className="flex items-start justify-between gap-2">
              <div className="min-w-0">
                <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-slate-500">{GROUP_AGREEMENT_KIND_LABEL[row.kind]}</p>
                <p className="text-[14px] font-extrabold text-slate-900">{row.title}</p>
              </div>
              {row.hasDocument && (
                <ITButton
                  variant="text"
                  color="secondary"
                  size="sm"
                  onClick={() => void openBlob(() => nomApi.myGroupAgreementDocument(row.id)).catch((cause) => setError(errorMessage(cause, tr("group.openError"))))}
                >
                  <span className="inline-flex items-center gap-1"><LuFileText size={13} /> {tr("group.document")}</span>
                </ITButton>
              )}
            </div>
            <p className="mt-1 text-[12.5px] leading-relaxed text-slate-600">{row.summary}</p>
            <div className="mt-2 flex flex-wrap items-center gap-1 text-[11px]">
              {row.schedules.map((schedule) => (
                <span key={schedule.id} className="inline-flex items-center gap-1 rounded-full bg-slate-100 px-2 py-0.5 font-semibold text-slate-600">
                  <LuUsers size={11} /> {schedule.name}
                </span>
              ))}
              {row.mealCountsAsWorked && <span className="rounded-full bg-amber-50 px-2 py-0.5 font-bold text-amber-700">{tr("group.mealWorked")}</span>}
              <span className="text-slate-500">
                {row.effectiveTo ? tr("agreements.range", { from: dayOf(row.effectiveFrom), to: dayOf(row.effectiveTo) }) : tr("agreements.from", { from: dayOf(row.effectiveFrom) })}
              </span>
            </div>
          </li>
        ))}
      </ul>
    </HeroCard>
  </div>
  );
};
