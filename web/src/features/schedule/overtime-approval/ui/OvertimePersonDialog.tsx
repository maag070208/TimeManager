import { ITAlert, ITBadget, ITButton, ITDialog, ITFlex, ITText } from "@axzydev/axzy_ui_system";
import { FaCheck, FaTimes } from "react-icons/fa";
import { LuLock } from "react-icons/lu";
import type { OvertimeDayRow } from "@entities/overtime";
import { punchTime, workedTime } from "@entities/schedule";
import { dateLocale } from "@shared/i18n";
import type { UseOvertimeApproval } from "../model/useOvertimeApproval";

/** "Mié 07 oct" de una clave de día (`YYYY-MM-DD`), sin corrimiento de zona. */
const dayLabel = (dayKey: string): string => {
  const text = new Date(`${dayKey}T12:00:00Z`)
    .toLocaleDateString(dateLocale(), { weekday: "short", day: "2-digit", month: "short", timeZone: "UTC" })
    .replace(/[.,]/g, "");
  return text.charAt(0).toUpperCase() + text.slice(1);
};

const shortDate = (date: Date): string =>
  date.toLocaleDateString(dateLocale(), { day: "numeric", month: "long" });

/** Días con extra de una persona en la semana: aprobar, rechazar y confirmar la semana. */
export default function OvertimePersonDialog({ fx }: { fx: UseOvertimeApproval }) {
  const { t, reviewing: person, canApprove, canConfirm } = fx;
  if (!person) return null;

  const frozen = person.ledger?.status === "CONFIRMED" || person.ledger?.status === "CLOSED";
  const decidable = canApprove && !frozen;

  const shiftOf = (d: OvertimeDayRow) => {
    const exit = d.exitAt ? punchTime(d.exitAt, d.date, fx.timezone) : "—";
    if (d.withoutSchedule) return `${t("columns.noSchedule")} → ${exit}`;
    if (d.restDay) return `${t("columns.restDay")} → ${exit}`;
    return `${d.shift ?? "—"} → ${exit}`;
  };

  const stateOf = (d: OvertimeDayRow) => {
    if (d.status === "PENDING") {
      if (!decidable) return <ITBadget color="warning" size="sm">{t("statusPending")}</ITBadget>;
      const item = [{ userId: d.userId, date: d.date }];
      return (
        <ITFlex align="center" gap={2} justify="end">
          <ITButton variant="outlined" color="danger" size="sm" title={t("actions.reject")} aria-label={t("actions.reject")} disabled={fx.saving} onClick={() => fx.startReject(item)}>
            <FaTimes size={11} />
          </ITButton>
          <ITButton variant="filled" color="success" size="sm" disabled={fx.saving} onClick={() => void fx.approveDays(item)}>
            <ITFlex align="center" gap={1}>
              <FaCheck size={11} className="text-white" />
              <ITText as="span" className="text-[11px] font-bold text-white">{t("actions.approve")}</ITText>
            </ITFlex>
          </ITButton>
        </ITFlex>
      );
    }
    const approved = d.status === "APPROVED";
    return (
      <ITFlex direction="column" align="end" gap={0.5}>
        <ITBadget color={approved ? "success" : "danger"} size="sm">{approved ? t("badge.approved") : t("badge.rejected")}</ITBadget>
        {d.decidedByName && <ITText className="text-[10px] text-slate-500">{t("decidedByName", { name: d.decidedByName })}</ITText>}
      </ITFlex>
    );
  };

  const ledger = person.ledger;
  const facts = [
    ...(canApprove ? [{ label: t("week.pending"), value: workedTime(person.pendingMin), tone: "text-amber-700" }] : []),
    { label: t("week.approved"), value: workedTime(person.approvedMin), tone: "text-emerald-700" },
    { label: t("week.double"), value: workedTime(ledger?.otDoubleMin ?? 0), tone: "text-slate-800" },
    { label: t("week.triple"), value: workedTime((ledger?.otTripleMin ?? 0) + (ledger?.otIllegalMin ?? 0)), tone: (ledger?.otIllegalMin ?? 0) > 0 ? "text-rose-700" : "text-slate-800" },
  ];

  return (
    <ITDialog isOpen onClose={fx.closeReview} title={t("week.dialogTitle", { name: person.employeeName })} className="max-w-3xl">
      <ITFlex direction="column" gap={4}>
        <ITText muted className="!text-[12px]">
          {t("week.dialogWeek", { from: shortDate(fx.weekRange[0]), to: shortDate(fx.weekRange[1]) })}
          {person.departmentName ? ` · ${person.departmentName}` : ""}
        </ITText>

        <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
          {facts.map((f) => (
            <div key={f.label} className="rounded-xl border border-slate-100 bg-slate-50/60 px-3 py-2">
              <ITText className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-500">{f.label}</ITText>
              <ITText className={`text-[18px] font-black tabular-nums ${f.tone}`}>{f.value}</ITText>
            </div>
          ))}
        </div>

        {frozen && (
          <ITAlert variant="success">
            <ITFlex align="center" gap={2}><LuLock size={13} />{t("week.frozen")}</ITFlex>
          </ITAlert>
        )}

        <div className="overflow-hidden rounded-xl border border-slate-100">
          <table className="w-full text-left">
            <thead className="bg-slate-50 text-[10.5px] uppercase tracking-[0.08em] text-slate-500">
              <tr>
                <th className="px-3 py-2 font-semibold">{t("columns.date")}</th>
                <th className="px-3 py-2 font-semibold">{t("columns.shiftExit")}</th>
                <th className="px-3 py-2 font-semibold">{t("columns.extra")}</th>
                <th className="px-3 py-2 text-right font-semibold">{t("status")}</th>
              </tr>
            </thead>
            <tbody>
              {person.days.map((d) => (
                <tr key={d.date} className="border-t border-slate-100" data-testid={`overtime-day-${d.date}`}>
                  <td className="px-3 py-2 text-[12px] font-semibold text-slate-700">{dayLabel(d.date)}</td>
                  <td className="px-3 py-2 font-mono text-[12px] text-slate-700">{shiftOf(d)}</td>
                  <td className="px-3 py-2 text-[13px] font-black tabular-nums text-amber-700">
                    +{workedTime(canApprove ? d.extraMin : d.approvedExtraMin)}
                  </td>
                  <td className="px-3 py-2">{stateOf(d)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        <ITText muted className="!text-[11px]">{t("week.legalHint")}</ITText>

        <ITFlex justify="end" gap={2} wrap="wrap">
          <ITButton variant="outlined" color="gray" onClick={fx.closeReview}>{t("week.close")}</ITButton>
          {decidable && person.pendingDays > 0 && (
            <ITButton variant="outlined" color="success" disabled={fx.saving} onClick={() => void fx.approvePending(person)}>
              {t("week.approvePending")}
            </ITButton>
          )}
          {canConfirm && ledger && !frozen && (
            <ITButton
              variant="filled"
              color="primary"
              disabled={fx.saving || person.pendingDays > 0}
              title={person.pendingDays > 0 ? t("week.confirmBlocked") : undefined}
              onClick={() => void fx.confirmWeek(person)}
            >
              {t("week.confirm")}
            </ITButton>
          )}
        </ITFlex>
        {canConfirm && ledger && !frozen && person.pendingDays > 0 && (
          <ITText muted className="!text-[11px] text-right">{t("week.confirmBlocked")}</ITText>
        )}
      </ITFlex>
    </ITDialog>
  );
}
