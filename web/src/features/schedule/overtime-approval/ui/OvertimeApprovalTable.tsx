import { useMemo } from "react";
import { DataTable } from "@shared/ui/data-table";
import { ITAlert, ITBadget, ITButton, ITCard, ITCheckbox, ITFlex, ITInput, ITSearchSelect, ITText, ITToast } from "@axzydev/axzy_ui_system";
import type { Column } from "@axzydev/axzy_ui_system";
import { FaCheck, FaTimes } from "react-icons/fa";
import { LuLock } from "react-icons/lu";
import { workedTime } from "@entities/schedule";
import { PeriodPicker } from "@shared/ui/period-picker";
import { ProfileAvatar } from "@shared/ui/profile-avatar";
import { BentoKpiGrid } from "@shared/ui/bento-filter-cards";
import { ContentSkeleton } from "@shared/ui/content-skeleton";
import { TicState } from "@shared/ui/tic";
import { HelpTip } from "@shared/ui/help-tip";
import type { PersonWeek, UseOvertimeApproval } from "../model/useOvertimeApproval";
import OvertimePersonDialog from "./OvertimePersonDialog";
import OvertimeRejectDialog from "./OvertimeRejectDialog";

/** "America/Tijuana" → "Tijuana". */
const cityOf = (timezone: string): string => (timezone.split("/").pop() ?? timezone).replace(/_/g, " ");

/** Tiempo extra de la semana: una fila por persona; sus días se revisan en un diálogo. */
export default function OvertimeApprovalTable({ fx }: { fx: UseOvertimeApproval }) {
  const { t, canApprove, totals } = fx;
  const tr = t as unknown as (key: string, options?: Record<string, unknown>) => string;

  const pickerLabels = useMemo(
    () => ({
      periods: { DAY: "", WEEK: t("periodTabs.WEEK"), FORTNIGHT: "", MONTH: "" },
      date: t("week.pickerWeek"),
      previous: t("filters.previous"),
      next: t("filters.next"),
    }),
    [t]
  );

  const departmentOptions = useMemo(
    () => [
      { value: "", label: t("filters.allDepartments") },
      ...fx.departments.data.map((d) => ({ value: d.id, label: d.name })),
    ],
    [fx.departments, t]
  );

  const weekState = (p: PersonWeek) => {
    const status = p.ledger?.status;
    if (status === "CONFIRMED" || status === "CLOSED") {
      return (
        <ITBadget color="success" size="sm">
          <ITFlex align="center" gap={1}>
            <LuLock size={10} />
            {status === "CLOSED" ? t("week.closed") : t("week.confirmed")}
          </ITFlex>
        </ITBadget>
      );
    }
    return p.pendingDays > 0 ? (
      <ITBadget color="warning" size="sm">{t("week.pendingDays", { count: p.pendingDays })}</ITBadget>
    ) : (
      <ITBadget color="gray" size="sm">{t("week.draft")}</ITBadget>
    );
  };

  const selectColumn: Column<PersonWeek> = {
    key: "select",
    label: (
      <ITCheckbox name="overtimeSelectAll" checked={fx.allSelected} disabled={!fx.hasPending} onChange={fx.toggleAll} />
    ) as unknown as string,
    type: "actions",
    width: 56,
    actions: (p) =>
      p.pendingDays > 0 ? (
        <ITCheckbox name={`sel-${p.userId}`} checked={fx.selected.has(p.userId)} onChange={() => fx.togglePerson(p.userId)} />
      ) : null,
  };

  const columns: Column<PersonWeek>[] = [
    ...(canApprove ? [selectColumn] : []),
    {
      key: "employeeName",
      label: t("week.person"),
      type: "string",
      width: 250,
      render: (p) => (
        <ITFlex align="center" gap={3}>
          <ProfileAvatar name={p.employeeName} size="md" />
          <ITFlex direction="column" className="min-w-0">
            <ITText className="truncate text-[13px] font-bold text-slate-800">{p.employeeName}</ITText>
            <ITText className="truncate text-[11px] text-slate-500">
              {[p.employeeNumber ? `#${p.employeeNumber}` : null, p.departmentName].filter(Boolean).join(" · ")}
            </ITText>
          </ITFlex>
        </ITFlex>
      ),
    },
    ...(canApprove
      ? [
          {
            key: "pendingMin",
            label: t("week.pending"),
            type: "number",
            width: 110,
            render: (p: PersonWeek) => (
              <ITText className={`text-[13px] font-black tabular-nums ${p.pendingMin > 0 ? "text-amber-700" : "text-slate-400"}`}>
                {workedTime(p.pendingMin)}
              </ITText>
            ),
          } as Column<PersonWeek>,
        ]
      : []),
    {
      key: "approvedMin",
      label: t("week.approved"),
      type: "number",
      width: 110,
      render: (p) => <ITText className="text-[13px] font-bold tabular-nums text-emerald-700">{workedTime(p.approvedMin)}</ITText>,
    },
    {
      key: "double",
      label: t("week.double"),
      type: "number",
      width: 90,
      render: (p) => <ITText className="text-[13px] tabular-nums text-slate-700">{workedTime(p.ledger?.otDoubleMin ?? 0)}</ITText>,
    },
    {
      key: "triple",
      label: t("week.triple"),
      type: "number",
      width: 90,
      render: (p) => {
        const illegal = p.ledger?.otIllegalMin ?? 0;
        return (
          <ITText className={`text-[13px] tabular-nums ${illegal > 0 ? "font-bold text-rose-700" : "text-slate-700"}`}>
            {workedTime((p.ledger?.otTripleMin ?? 0) + illegal)}
          </ITText>
        );
      },
    },
    {
      key: "state",
      label: t("week.state"),
      type: "string",
      width: 220,
      render: (p) => (
        <ITFlex direction="column" align="start" gap={1}>
          {weekState(p)}
          {(p.ledger?.violations ?? []).map((v) => (
            <ITBadget key={v} color="danger" size="sm">{tr(`week.violations.${v}`, { defaultValue: v })}</ITBadget>
          ))}
        </ITFlex>
      ),
    },
    {
      key: "actions",
      label: "",
      type: "actions",
      width: 120,
      actions: (p) => (
        <ITButton variant="outlined" color="secondary" size="sm" onClick={() => fx.openReview(p.userId)}>
          <ITText as="span" className="text-[11px] font-bold">{t("week.review")}</ITText>
        </ITButton>
      ),
    },
  ];

  const fetchData = async (params: { page: number; limit: number }) => {
    const start = (params.page - 1) * params.limit;
    return { data: fx.people.slice(start, start + params.limit), total: fx.people.length };
  };

  return (
    <ITFlex direction="column" gap={4}>
      {fx.error && (
        <ITAlert variant="error" dismissible onDismiss={() => fx.setError(null)}>
          {fx.error}
        </ITAlert>
      )}

      <BentoKpiGrid
        items={[
          ...(canApprove
            ? [{ id: "pending", label: t("week.kpiPending"), value: workedTime(totals.pendingMin), caption: t("week.people", { count: totals.pendingPeople }), tone: totals.pendingMin > 0 ? ("warning" as const) : ("success" as const) }]
            : []),
          { id: "approved", label: t("week.kpiApproved"), value: workedTime(totals.approvedMin), caption: t("week.kpiApprovedCaption"), tone: "success" },
          { id: "double", label: t("week.kpiDouble"), value: workedTime(totals.doubleMin), caption: t("week.kpiDoubleCaption"), tone: "neutral" },
          {
            id: "triple",
            label: t("week.kpiTriple"),
            value: workedTime(totals.tripleMin + totals.illegalMin),
            caption: t("week.kpiTripleCaption", { illegal: workedTime(totals.illegalMin) }),
            tone: totals.illegalMin > 0 ? "danger" : "neutral",
          },
        ]}
      />

      <ITCard contentClassName="!p-0">
        <ITFlex wrap="wrap" align="end" gap={3} className="border-b border-slate-200/70 px-5 py-4">
          <PeriodPicker
            name="overtime"
            showPeriods={false}
            period="WEEK"
            onPeriodChange={() => undefined}
            date={fx.date}
            range={fx.weekRange}
            onDateChange={fx.setDate}
            onPrevious={fx.previousWeek}
            onNext={fx.nextWeek}
            labels={pickerLabels}
          />
          <ITFlex className="min-w-[200px] flex-1">
            <ITSearchSelect
              name="overtimeDepartment"
              label={t("filters.department")}
              options={departmentOptions}
              value={fx.departmentId}
              onChange={(value) => fx.setDepartmentId(String(value))}
              className="w-full min-w-0"
            />
          </ITFlex>
          <ITFlex className="min-w-[200px] flex-1">
            <ITInput
              name="overtimeEmployee"
              label={t("filters.employee")}
              placeholder={t("filters.employeePlaceholder")}
              value={fx.search}
              onChange={(e) => fx.setSearch(e.target.value)}
              className="w-full min-w-0"
            />
          </ITFlex>
          <ITFlex align="center" gap={1} className="w-full">
            <ITText muted className="!text-[11px]">
              {t("timezone", { city: cityOf(fx.timezone) })} · {t("week.legalHint")}
            </ITText>
            <HelpTip text="Tiempo extra = lo trabajado después de la salida programada del turno, menos la tolerancia de salida y solo si alcanza el mínimo del horario. Las dobles y triples siguen la LFT 2026 y solo cuentan las horas aprobadas." />
          </ITFlex>
        </ITFlex>

        {canApprove && fx.selectedCount > 0 && (
          <ITFlex align="center" wrap="wrap" gap={2} className="px-5 pb-2 pt-3">
            <ITFlex align="center" wrap="wrap" gap={2} className="ml-auto rounded-full bg-[color-mix(in_srgb,var(--color-primary)_7%,transparent)] px-3 py-1.5">
              <ITText className="!text-[12px] font-bold">{t("week.people", { count: fx.selectedCount })}</ITText>
              <ITButton variant="text" color="gray" size="sm" onClick={fx.clearSelection}>
                <ITText className="text-[11px] font-bold">{t("actions.clearSelection")}</ITText>
              </ITButton>
              <ITButton variant="outlined" color="danger" size="sm" disabled={fx.saving} onClick={fx.startRejectSelected}>
                <ITFlex align="center" gap={1}>
                  <FaTimes size={11} />
                  <ITText className="text-[11px] font-bold">{t("actions.reject")}</ITText>
                </ITFlex>
              </ITButton>
              <ITButton variant="filled" color="success" size="sm" disabled={fx.saving} onClick={() => void fx.approveSelected()}>
                <ITFlex align="center" gap={1}>
                  <FaCheck size={11} className="text-white" />
                  <ITText as="span" className="text-[11px] font-bold text-white">{t("week.approvePending")}</ITText>
                </ITFlex>
              </ITButton>
            </ITFlex>
          </ITFlex>
        )}

        {fx.loading && fx.people.length === 0 ? (
          <div className="p-5"><ContentSkeleton size="sm" /></div>
        ) : fx.people.length === 0 ? (
          <div className="p-5"><TicState kind="empty" size="sm" title={t("week.emptyTitle")} description={t("week.emptyHint")} /></div>
        ) : (
          <DataTable
            key={fx.version}
            showViewToggle={false}
            defaultItemsPerPage={50}
            itemsPerPageOptions={[25, 50, 100]}
            layout="fixed"
            density="compact"
            rowHeight={56}
            columns={columns as unknown as Column<Record<string, unknown>>[]}
            fetchData={fetchData as never}
            onRowClick={(row) => fx.openReview((row as unknown as PersonWeek).userId)}
          />
        )}
      </ITCard>

      <OvertimePersonDialog fx={fx} />
      {canApprove && <OvertimeRejectDialog fx={fx} />}

      {fx.toast && (
        <ITToast message={fx.toast.message} type={fx.toast.type} position="bottom-center" duration={3000} onClose={() => fx.setToast(null)} />
      )}
    </ITFlex>
  );
}
