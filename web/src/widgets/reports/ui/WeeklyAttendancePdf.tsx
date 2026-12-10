import { Document, Page, StyleSheet, Text, View } from "@react-pdf/renderer";
import { useTranslation } from "react-i18next";
import {
  WEEKLY_APPROVAL_COLORS,
  WEEKLY_MERGED_STATUSES,
  WEEKLY_STATUS_COLORS,
  dayHeader,
  dayLabel,
  hoursDecimal,
  punchTime,
  type WeeklyAttendanceDetailRow,
  type WeeklyAttendancePdfPayload,
  type WeeklyAttendanceRow,
} from "@entities/schedule";
import { PDF_COLORS, pdfDay, pdfTheme, pdfTimestamp } from "@shared/pdf/theme";
import { formatMinutesAsHhMm } from "@shared/utils/dates";
import PdfKpis, { type PdfKpi } from "@shared/pdf/PdfKpis";
import { dyn } from "@shared/i18n/dyn";
import PdfLetterhead from "@shared/pdf/PdfLetterhead";
import PdfFooter from "@shared/pdf/PdfFooter";

const styles = StyleSheet.create({
  dayCell: {
    paddingHorizontal: 2,
    alignItems: "center",
    justifyContent: "center",
  },
  totalHours: { fontSize: 8.6, fontFamily: "Helvetica-Bold", color: PDF_COLORS.ink },
  totalLine: { fontSize: 6.6, color: PDF_COLORS.muted, marginTop: 1.5 },
  dayRange: { fontSize: 6.8, color: "#334155" },
  dayStatus: { fontSize: 6.6 },
  incident: { fontSize: 5.6, color: "#d97706", marginTop: 1 },
});

/** Colores de texto equivalentes a las clases de la tabla (slate/emerald/amber). */
const TEXT = {
  name: "#1e293b", // slate-800
  strong: "#334155", // slate-700
  soft: "#475569", // slate-600
  muted: "#64748b", // slate-500
  faint: "#cbd5e1", // slate-300
  overtime: "#047857", // emerald-700 (HE aprob.)
  absence: "#b45309", // amber-700 (Faltas)
};

// Anchos en puntos (LETTER apaisado ≈ 720 útiles). Deben sumar ≈ 720.
const SUMMARY_COL = { code: 40, employee: 130, day: 60, total: 110 };
const DETAIL_COL = {
  employee: 150,
  day: 70,
  status: 90,
  entry: 60,
  exit: 60,
  hours: 45,
  extra: 60,
  missing: 56,
  shift: 129,
};

/**
 * Pre Nómina semanal: réplica de la tabla de la pantalla (mismas filas y
 * columnas), con el diseño de la web: membrete blanco, indicadores con tono y
 * tabla de encabezado claro.
 */
export default function WeeklyAttendancePdf({ report, mode, rows, meta }: WeeklyAttendancePdfPayload) {
  const { t } = useTranslation("weekly-attendance");
  const tt = dyn(t);
  const { days, timezone } = report.range;
  const title = t("pdf.title");
  const department = meta.departmentName ?? t("filters.allDepartments");
  const week = `${pdfDay(days[0])} — ${pdfDay(days[6])}`;
  const groupByDepartment = !meta.departmentName;

  const s = report.summary;
  const cards: PdfKpi[] = [
    { label: t("kpis.people"), value: String(s.people), tone: "neutral" },
    { label: t("kpis.worked"), value: hoursDecimal(s.workedMin), tone: "info" },
    { label: t("kpis.overtime"), value: hoursDecimal(s.extraMin), tone: "warning" },
    { label: t("kpis.approved"), value: hoursDecimal(s.approvedExtraMin), tone: "success" },
    { label: t("kpis.absences"), value: String(s.absences), tone: s.absences ? "danger" : "neutral" },
    { label: t("kpis.incomplete"), value: String(s.incompleteDays), tone: s.incompleteDays ? "warning" : "neutral" },
  ];

  const subOf = (clock: string, departmentName: string | null) =>
    groupByDepartment && departmentName ? `${clock} · ${departmentName}` : clock;

  const summaryDay = (row: WeeklyAttendanceRow, i: number) => {
    const day = row.days[i];
    if (!day || day.status === "FUTURE") {
      return (
        <View key={`d${i}`} style={[styles.dayCell, { width: SUMMARY_COL.day }]}>
          <Text style={[pdfTheme.cellMuted, { color: TEXT.faint }]}>—</Text>
        </View>
      );
    }
    if (WEEKLY_MERGED_STATUSES.includes(day.status)) {
      return (
        <View key={`d${i}`} style={[styles.dayCell, { width: SUMMARY_COL.day }]}>
          <Text style={[styles.dayStatus, { color: WEEKLY_STATUS_COLORS[day.status].text }]}>
            {tt(`statusShort.${day.status}`)}
          </Text>
        </View>
      );
    }
    const entry = day.entryAt ? punchTime(day.entryAt, day.date, timezone) : null;
    const exit = day.exitAt ? punchTime(day.exitAt, day.date, timezone) : null;
    const missingExit = !!entry && !exit;
    const missingEntry = !entry && !!exit;
    return (
      <View key={`d${i}`} style={[styles.dayCell, { width: SUMMARY_COL.day }]}>
        <Text style={styles.dayRange}>
          {entry ?? "?"} - {exit ?? "?"}
        </Text>
        {(missingExit || missingEntry) && (
          <Text style={styles.incident}>{missingExit ? t("noExit") : t("noEntry")}</Text>
        )}
      </View>
    );
  };

  const summaryRows = rows as WeeklyAttendanceRow[];
  const detailRows = rows as WeeklyAttendanceDetailRow[];

  return (
    <Document title={title} author="CheckLab">
      <Page size="LETTER" orientation="landscape" style={pdfTheme.page}>
        <View fixed>
          <PdfLetterhead title={title} subtitle={`${department} · ${week} · ${tt(`view.${mode.toLowerCase()}`)} · ${timezone}`} generatedAt={pdfTimestamp(new Date(), timezone)} />
        </View>

        <View style={pdfTheme.content}>
          <PdfKpis items={cards} />

          {mode === "SUMMARY" ? (
            <>
              <View style={pdfTheme.tableHeader} fixed>
                <View style={{ width: SUMMARY_COL.code }}>
                  <Text style={pdfTheme.tableHeaderText}>{t("columns.code")}</Text>
                </View>
                <View style={{ width: SUMMARY_COL.employee }}>
                  <Text style={pdfTheme.tableHeaderText}>{t("columns.employee")}</Text>
                </View>
                {days.map((day) => (
                  <View key={day} style={{ width: SUMMARY_COL.day }}>
                    <Text style={[pdfTheme.tableHeaderText, { textAlign: "center" }]}>{dayHeader(day)}</Text>
                  </View>
                ))}
                <View style={{ width: SUMMARY_COL.total, paddingLeft: 10 }}>
                  <Text style={pdfTheme.tableHeaderText}>{t("columns.total")}</Text>
                </View>
              </View>

              {summaryRows.map((row, i) => (
                <View key={row.userId + i} wrap={false} style={i % 2 === 0 ? pdfTheme.tableRow : pdfTheme.tableRowAlt}>
                  <View style={{ width: SUMMARY_COL.code }}>
                    <Text style={pdfTheme.cellMuted}>{row.clockNumbers.join(", ") || row.employeeNumber || "—"}</Text>
                  </View>
                  <View style={{ width: SUMMARY_COL.employee }}>
                    <Text style={[pdfTheme.cellDescTitle, { color: TEXT.name }]}>{row.name}</Text>
                    {(!row.linked || row.withoutSchedule) && (
                      <Text style={pdfTheme.cellDescSub}>
                        {!row.linked ? t("unlinked") : t("withoutSchedule")}
                      </Text>
                    )}
                  </View>
                  {row.days.map((_day, di) => summaryDay(row, di))}
                  <View style={{ width: SUMMARY_COL.total, paddingLeft: 10 }}>
                    <Text style={styles.totalHours}>{hoursDecimal(row.totals.workedMin)} h · {formatMinutesAsHhMm(row.totals.workedMin)}</Text>
                    <Text style={styles.totalLine}>
                      {t("columns.approved")}{" "}
                      <Text style={row.totals.approvedExtraMin ? { color: TEXT.overtime, fontFamily: "Helvetica-Bold" } : {}}>
                        {hoursDecimal(row.totals.approvedExtraMin)}
                      </Text>
                      {"  ·  "}
                      {t("columns.absences")}{" "}
                      <Text style={row.totals.absences ? { color: TEXT.absence, fontFamily: "Helvetica-Bold" } : {}}>
                        {row.totals.absences}
                      </Text>
                    </Text>
                  </View>
                </View>
              ))}
            </>
          ) : (
            <>
              <View style={pdfTheme.tableHeader} fixed>
                <View style={{ width: DETAIL_COL.employee }}>
                  <Text style={pdfTheme.tableHeaderText}>{t("columns.employee")}</Text>
                </View>
                <View style={{ width: DETAIL_COL.day }}>
                  <Text style={pdfTheme.tableHeaderText}>{t("columns.day")}</Text>
                </View>
                <View style={{ width: DETAIL_COL.status }}>
                  <Text style={pdfTheme.tableHeaderText}>{t("columns.status")}</Text>
                </View>
                <View style={{ width: DETAIL_COL.entry }}>
                  <Text style={pdfTheme.tableHeaderText}>{t("columns.entry")}</Text>
                </View>
                <View style={{ width: DETAIL_COL.exit }}>
                  <Text style={pdfTheme.tableHeaderText}>{t("columns.exit")}</Text>
                </View>
                <View style={{ width: DETAIL_COL.hours }}>
                  <Text style={[pdfTheme.tableHeaderText, { textAlign: "right" }]}>{t("columns.hours")}</Text>
                </View>
                <View style={{ width: DETAIL_COL.extra }}>
                  <Text style={[pdfTheme.tableHeaderText, { textAlign: "right" }]}>{t("columns.overtime")}</Text>
                </View>
                <View style={{ width: DETAIL_COL.missing }}>
                  <Text style={[pdfTheme.tableHeaderText, { textAlign: "right" }]}>{t("columns.missing")}</Text>
                </View>
                <View style={{ width: DETAIL_COL.shift, paddingLeft: 12 }}>
                  <Text style={pdfTheme.tableHeaderText}>{t("columns.shift")}</Text>
                </View>
              </View>

              {detailRows.map((row, i) => {
                const day = row.day;
                return (
                  <View
                    key={`${row.userId}-${day.date}-${i}`}
                    wrap={false}
                    style={i % 2 === 0 ? pdfTheme.tableRow : pdfTheme.tableRowAlt}
                  >
                    <View style={{ width: DETAIL_COL.employee }}>
                      <Text style={[pdfTheme.cellDescTitle, { color: TEXT.name }]}>{row.name}</Text>
                      <Text style={pdfTheme.cellDescSub}>{subOf(row.clock, row.departmentName)}</Text>
                    </View>
                    <View style={{ width: DETAIL_COL.day }}>
                      <Text style={[pdfTheme.cell, { color: TEXT.soft }]}>{dayLabel(day.date)}</Text>
                    </View>
                    <View style={{ width: DETAIL_COL.status }}>
                      <Text style={[styles.dayStatus, { color: WEEKLY_STATUS_COLORS[day.status].text }]}>
                        {tt(`status.${day.status}`)}
                      </Text>
                    </View>
                    <View style={{ width: DETAIL_COL.entry }}>
                      <Text style={pdfTheme.cell}>{punchTime(day.entryAt, day.date, timezone)}</Text>
                    </View>
                    <View style={{ width: DETAIL_COL.exit }}>
                      <Text style={pdfTheme.cell}>{punchTime(day.exitAt, day.date, timezone)}</Text>
                    </View>
                    <View style={{ width: DETAIL_COL.hours }}>
                      <Text style={[pdfTheme.cellBold, { textAlign: "right", color: TEXT.strong }]}>
                        {hoursDecimal(day.workedMin)}
                      </Text>
                    </View>
                    <View style={{ width: DETAIL_COL.extra }}>
                      <Text style={day.extraMin ? [pdfTheme.cellBold, { textAlign: "right", color: TEXT.overtime }] : [pdfTheme.cellMuted, { textAlign: "right" }]}>
                        {hoursDecimal(day.extraMin)}
                      </Text>
                      {day.extraMin > 0 && day.approval && (
                        <Text style={[pdfTheme.cellMuted, { textAlign: "right", color: WEEKLY_APPROVAL_COLORS[day.approval] }]}>
                          {tt(`approval.${day.approval}`)}
                        </Text>
                      )}
                    </View>
                    <View style={{ width: DETAIL_COL.missing }}>
                      <Text style={day.missingMin ? [pdfTheme.cellBold, { textAlign: "right", color: TEXT.absence }] : [pdfTheme.cellMuted, { textAlign: "right" }]}>
                        {hoursDecimal(day.missingMin)}
                      </Text>
                    </View>
                    <View style={{ width: DETAIL_COL.shift, paddingLeft: 12 }}>
                      <Text style={[pdfTheme.cellMuted, { color: TEXT.muted }]}>{day.shift ?? "—"}</Text>
                    </View>
                  </View>
                );
              })}
            </>
          )}
        </View>

        <PdfFooter />
      </Page>
    </Document>
  );
}
