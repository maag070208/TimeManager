import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import {
  overtimeApi,
  type OvertimeDayRow,
  type OvertimeSummary,
} from "@entities/overtime";
import { scheduleApi, type WeeklyOvertimeRow } from "@entities/schedule";
import { useDepartmentOptions } from "@entities/department";
import { useWeekStartDay } from "@entities/sys-config";
import { useDebouncedValue } from "@shared/lib/useDebouncedValue";
import { periodRangeOf, shiftPeriod, toDateInput } from "@shared/lib/reportPeriod";
import { dateAtNoonFromKey } from "@shared/utils/dates";
import { useTenantTimezone, useTenantTodayKey } from "@entities/user";
import { formatDateTime, formatMinutesAsHhMm } from "@shared/utils/dates";
import { fileName } from "@shared/i18n";
import type { DownloadOvertimePdf } from "./types";
import { errorMessage } from "@shared/api/errors";

/** Día que se aprueba o rechaza. */
export interface SelectedDay {
  userId: string;
  date: string;
}

/** Semana de una persona: sus días con extra y su clasificación legal. */
export interface PersonWeek {
  userId: string;
  employeeName: string;
  employeeNumber: string | null;
  departmentName: string | null;
  days: OvertimeDayRow[];
  pendingDays: number;
  pendingMin: number;
  approvedMin: number;
  rejectedMin: number;
  ledger: WeeklyOvertimeRow | null;
}

const BROWSER_TIMEZONE =
  Intl.DateTimeFormat().resolvedOptions().timeZone || "America/Mexico_City";

interface Toast {
  message: string;
  type: "success" | "error";
}

/** Rechazo en curso: los días y el motivo opcional que se captura en el diálogo. */
export interface RejectDraft {
  items: SelectedDay[];
  note: string;
}

interface UseOvertimeApprovalOptions {
  /** Quien aprueba decide día por día; el resto (RH) solo ve lo aprobado. */
  canApprove: boolean;
  /** Quien puede congelar la semana de una persona. */
  canConfirm: boolean;
  /** Generador del PDF, inyectado desde la página. */
  downloadPdf: DownloadOvertimePdf;
}

const pendingOf = (days: OvertimeDayRow[]): SelectedDay[] =>
  days.filter((d) => d.status === "PENDING").map((d) => ({ userId: d.userId, date: d.date }));

/**
 * Tiempo extra de una semana: los días con extra por persona (aprobar o
 * rechazar cada uno) y la clasificación legal de la semana (dobles, triples,
 * excedente), que solo cuenta lo aprobado y se confirma cuando la persona ya no
 * tiene días por aprobar.
 */
export const useOvertimeApproval = ({ canApprove, canConfirm, downloadPdf }: UseOvertimeApprovalOptions) => {
  const { t } = useTranslation("overtime");
  const tenantTodayKey = useTenantTodayKey();
  const [date, setDate] = useState<Date>(() => dateAtNoonFromKey(tenantTodayKey));
  const [departmentId, setDepartmentId] = useState("");
  const [search, setSearch] = useState("");
  const q = useDebouncedValue(search.trim(), 350);

  const [days, setDays] = useState<OvertimeDayRow[]>([]);
  const [summary, setSummary] = useState<OvertimeSummary | null>(null);
  const [ledgers, setLedgers] = useState<WeeklyOvertimeRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [version, setVersion] = useState(0);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [reviewUserId, setReviewUserId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [toast, setToast] = useState<Toast | null>(null);
  const [saving, setSaving] = useState(false);
  const [rejectDraft, setRejectDraft] = useState<RejectDraft | null>(null);
  const [exportingPdf, setExportingPdf] = useState(false);
  const [exportingCsv, setExportingCsv] = useState(false);
  const departments = useDepartmentOptions();
  const weekStart = useWeekStartDay();
  const fallbackTimezone = useTenantTimezone() ?? BROWSER_TIMEZONE;
  /** Solo la última carga pinta: una respuesta vieja no pisa a una nueva. */
  const loadSeq = useRef(0);

  const weekRange = useMemo(() => periodRangeOf(date, "WEEK", weekStart), [date, weekStart]);
  const dateKey = toDateInput(date);

  /** Filtros con los que la API arma (y recalcula al decidir) los días de la semana. */
  const filters = useMemo<Record<string, string | number | boolean>>(() => {
    const f: Record<string, string | number | boolean> = { period: "WEEK", date: dateKey, status: "ALL" };
    if (departmentId) f.departmentId = departmentId;
    if (q) f.q = q;
    return f;
  }, [dateKey, departmentId, q]);

  const load = useCallback(async () => {
    const seq = ++loadSeq.current;
    setLoading(true);
    try {
      const loadDays = async () => {
        const allDays: OvertimeDayRow[] = [];
        let lastSummary: OvertimeSummary | null = null;
        for (let page = 1; ; page += 1) {
          const res = await overtimeApi.query({ page, limit: 200, filters });
          lastSummary = res.summary;
          allDays.push(...res.data);
          if (allDays.length >= res.total || res.data.length === 0) break;
        }
        return { allDays, lastSummary };
      };
      const [{ allDays, lastSummary }, weekly] = await Promise.all([loadDays(), scheduleApi.weeklyOvertime(dateKey)]);
      if (seq !== loadSeq.current) return;
      setDays(allDays);
      setSummary(lastSummary);
      setLedgers(weekly);
      setVersion((v) => v + 1);
      setError(null);
    } catch (e) {
      if (seq === loadSeq.current) setError(errorMessage(e, t("weekly.loadError")));
    } finally {
      if (seq === loadSeq.current) setLoading(false);
    }
  }, [filters, dateKey, t]);

  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    setSelected(new Set());
  }, [filters]);

  const people = useMemo<PersonWeek[]>(() => {
    const ledgerByUser = new Map(ledgers.map((l) => [l.userId, l]));
    const byUser = new Map<string, PersonWeek>();
    for (const day of days) {
      const person =
        byUser.get(day.userId) ??
        {
          userId: day.userId,
          employeeName: day.employeeName,
          employeeNumber: day.employeeNumber,
          departmentName: day.departmentName,
          days: [],
          pendingDays: 0,
          pendingMin: 0,
          approvedMin: 0,
          rejectedMin: 0,
          ledger: ledgerByUser.get(day.userId) ?? null,
        };
      person.days.push(day);
      if (day.status === "PENDING") {
        person.pendingDays += 1;
        person.pendingMin += day.extraMin;
      } else if (day.status === "APPROVED") {
        person.approvedMin += day.approvedExtraMin;
      } else {
        person.rejectedMin += day.extraMin;
      }
      byUser.set(day.userId, person);
    }
    for (const person of byUser.values()) person.days.sort((a, b) => a.date.localeCompare(b.date));
    return [...byUser.values()].sort(
      (a, b) => b.pendingMin - a.pendingMin || a.employeeName.localeCompare(b.employeeName)
    );
  }, [days, ledgers]);

  const totals = useMemo(
    () =>
      people.reduce(
        (acc, p) => ({
          pendingMin: acc.pendingMin + p.pendingMin,
          pendingPeople: acc.pendingPeople + (p.pendingDays > 0 ? 1 : 0),
          approvedMin: acc.approvedMin + p.approvedMin,
          doubleMin: acc.doubleMin + (p.ledger?.otDoubleMin ?? 0),
          tripleMin: acc.tripleMin + (p.ledger?.otTripleMin ?? 0),
          illegalMin: acc.illegalMin + (p.ledger?.otIllegalMin ?? 0),
        }),
        { pendingMin: 0, pendingPeople: 0, approvedMin: 0, doubleMin: 0, tripleMin: 0, illegalMin: 0 }
      ),
    [people]
  );

  const reviewing = useMemo(
    () => people.find((p) => p.userId === reviewUserId) ?? null,
    [people, reviewUserId]
  );

  const previousWeek = useCallback(() => setDate((d) => shiftPeriod(d, "WEEK", -1)), []);
  const nextWeek = useCallback(() => setDate((d) => shiftPeriod(d, "WEEK", 1)), []);

  const togglePerson = useCallback((userId: string) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(userId)) next.delete(userId);
      else next.add(userId);
      return next;
    });
  }, []);
  const clearSelection = useCallback(() => setSelected(new Set()), []);
  const withPending = useMemo(() => people.filter((p) => p.pendingDays > 0), [people]);
  const allSelected = withPending.length > 0 && withPending.every((p) => selected.has(p.userId));
  const toggleAll = useCallback(() => {
    setSelected(allSelected ? new Set() : new Set(withPending.map((p) => p.userId)));
  }, [allSelected, withPending]);

  const decide = useCallback(
    async (items: SelectedDay[], status: "APPROVED" | "REJECTED", note?: string): Promise<boolean> => {
      if (!canApprove || items.length === 0) return false;
      setSaving(true);
      try {
        const res = await overtimeApi.decide({
          filters,
          items,
          status,
          ...(note ? { note } : {}),
        });
        setToast({
          message:
            status === "APPROVED"
              ? t("toast.approved", { count: res.updated })
              : t("toast.rejected", { count: res.updated }),
          type: "success",
        });
        setSelected(new Set());
        void load();
        return true;
      } catch (e) {
        setToast({ message: errorMessage(e, t("toast.error")), type: "error" });
        return false;
      } finally {
        setSaving(false);
      }
    },
    [canApprove, filters, load, t]
  );

  const approveDays = useCallback((items: SelectedDay[]) => decide(items, "APPROVED"), [decide]);
  const approveSelected = useCallback(
    () => decide(people.filter((p) => selected.has(p.userId)).flatMap((p) => pendingOf(p.days)), "APPROVED"),
    [decide, people, selected]
  );
  const approvePending = useCallback((person: PersonWeek) => decide(pendingOf(person.days), "APPROVED"), [decide]);

  const startReject = useCallback(
    (items: SelectedDay[]) => {
      if (canApprove && items.length > 0) setRejectDraft({ items, note: "" });
    },
    [canApprove]
  );
  const startRejectSelected = useCallback(
    () => startReject(people.filter((p) => selected.has(p.userId)).flatMap((p) => pendingOf(p.days))),
    [startReject, people, selected]
  );
  const setRejectNote = useCallback((note: string) => setRejectDraft((d) => (d ? { ...d, note } : d)), []);
  const cancelReject = useCallback(() => {
    if (!saving) setRejectDraft(null);
  }, [saving]);
  const confirmReject = useCallback(async () => {
    if (!rejectDraft) return;
    const ok = await decide(rejectDraft.items, "REJECTED", rejectDraft.note.trim());
    if (ok) setRejectDraft(null);
  }, [decide, rejectDraft]);

  /** Congela la semana de la persona (la API la rechaza si quedan días por aprobar). */
  const confirmWeek = useCallback(
    async (person: PersonWeek) => {
      if (!canConfirm || !person.ledger) return;
      setSaving(true);
      try {
        await scheduleApi.confirmWeeklyOvertime(person.ledger.id);
        setToast({ message: t("weekly.confirmOk"), type: "success" });
        await load();
      } catch (e) {
        setToast({ message: errorMessage(e, t("weekly.confirmError")), type: "error" });
      } finally {
        setSaving(false);
      }
    },
    [canConfirm, load, t]
  );

  const exportPdf = useCallback(async () => {
    if (!summary || days.length === 0) {
      setToast({ message: t("exportEmpty"), type: "error" });
      return;
    }
    setExportingPdf(true);
    try {
      await downloadPdf({
        rows: days,
        summary,
        meta: { period: "WEEK", date: dateKey, timezone: summary.range.timezone || fallbackTimezone },
        canApprove,
      });
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setExportingPdf(false);
    }
  }, [summary, days, downloadPdf, dateKey, canApprove, fallbackTimezone, t]);

  const exportCsv = useCallback(() => {
    if (days.length === 0) {
      setToast({ message: t("exportEmpty"), type: "error" });
      return;
    }
    setExportingCsv(true);
    try {
      const statusKey = { PENDING: "statusPending", APPROVED: "statusApproved", REJECTED: "statusRejected" } as const;
      const header = [
        t("columns.employee"),
        t("columns.department"),
        t("columns.date"),
        t("columns.schedule"),
        canApprove ? t("columns.extra") : t("statusApproved"),
        t("status"),
        t("columns.decidedBy"),
        t("columns.decidedAt"),
        t("columns.note"),
      ];
      const lines = days.map((r) => [
        r.employeeNumber ? `${r.employeeName} (#${r.employeeNumber})` : r.employeeName,
        r.departmentName ?? "",
        r.date,
        r.scheduleName ?? t("columns.noSchedule"),
        formatMinutesAsHhMm(canApprove ? r.extraMin : r.approvedExtraMin),
        t(statusKey[r.status]),
        r.decidedByName ?? "",
        r.decidedAt ? formatDateTime(r.decidedAt) : "",
        r.note ?? "",
      ]);
      const escape = (c: unknown) => `"${String(c ?? "").replace(/"/g, '""')}"`;
      const csv = [header, ...lines].map((row) => row.map(escape).join(",")).join("\r\n");
      const blob = new Blob(["﻿" + csv], { type: "text/csv;charset=utf-8;" });
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = `${fileName("overtimeReport")}-week-${dateKey}.csv`;
      a.click();
      URL.revokeObjectURL(url);
    } finally {
      setExportingCsv(false);
    }
  }, [days, dateKey, t, canApprove]);

  return {
    t,
    canApprove,
    canConfirm,
    date,
    setDate,
    weekRange,
    previousWeek,
    nextWeek,
    departmentId,
    setDepartmentId,
    departments,
    search,
    setSearch,
    timezone: summary?.range.timezone || fallbackTimezone,
    loading,
    version,
    people,
    totals,
    total: days.length,
    selected,
    selectedCount: selected.size,
    togglePerson,
    clearSelection,
    allSelected,
    hasPending: withPending.length > 0,
    toggleAll,
    reviewing,
    openReview: setReviewUserId,
    closeReview: () => setReviewUserId(null),
    saving,
    approveDays,
    approveSelected,
    approvePending,
    startReject,
    startRejectSelected,
    rejectDraft,
    setRejectNote,
    cancelReject,
    confirmReject,
    confirmWeek,
    exportPdf,
    exportCsv,
    exportingPdf,
    exportingCsv,
    error,
    setError,
    toast,
    setToast,
  };
};

export type UseOvertimeApproval = ReturnType<typeof useOvertimeApproval>;
