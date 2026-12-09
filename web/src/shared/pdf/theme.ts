import { Font, StyleSheet } from "@react-pdf/renderer";

// Sin guiones de corte: «REG-ISTROS» o «previa-mente» se leen mal en un reporte.
// La palabra completa baja de renglón.
Font.registerHyphenationCallback((word) => [word]);

/** «18/11/2026 01:40» en la zona del cliente: la marca «Generado» de todos los PDFs. */
export const pdfTimestamp = (date: Date = new Date(), timeZone?: string): string => {
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone,
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  }).formatToParts(date);
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find((p) => p.type === type)?.value ?? "";
  return `${part("day")}/${part("month")}/${part("year")} ${part("hour")}:${part("minute")}`;
};

/** «11/11/2026» desde una clave de día `YYYY-MM-DD` (sin conversión de zona). */
export const pdfDay = (dayKey: string): string => {
  const [y, m, d] = dayKey.split("-");
  return d && m && y ? `${d}/${m}/${y}` : dayKey;
};

// Paleta del sistema de diseño de la web (slate + acentos suaves): los PDF se
// leen como una pantalla más de CheckLab, en blanco y con tarjetas.
export const PDF_COLORS = {
  band: "#1d2636",
  bandDark: "#0f172a",
  bandAccent: "#2563eb",
  ink: "#0f172a",
  muted: "#64748b",
  faint: "#94a3b8",
  light: "#f8fafc",
  border: "#e2e8f0",
  divider: "#eef2f6",
  white: "#ffffff",
  success: "#15803d",
  successBg: "#dcfce7",
  warning: "#b45309",
  warningBg: "#fef3c7",
  danger: "#dc2626",
  dangerBg: "#fee2e2",
  gray: "#64748b",
  grayBg: "#e2e8f0",
};

/** Franja inferior de cada tarjeta de indicador (los tonos de las tarjetas de la web). */
export const PDF_TONES = {
  info: "#93c5fd",
  success: "#86efac",
  warning: "#fcd34d",
  danger: "#fda4af",
  neutral: "#cbd5e1",
} as const;
export type PdfTone = keyof typeof PDF_TONES;

export const pdfTheme = StyleSheet.create({
  page: {
    paddingTop: 0,
    paddingLeft: 0,
    paddingRight: 0,
    paddingBottom: 44,
    fontSize: 9,
    fontFamily: "Helvetica",
    color: PDF_COLORS.ink,
    backgroundColor: PDF_COLORS.white,
  },
  content: {
    paddingHorizontal: 36,
    paddingTop: 16,
  },

  // ── Membrete (se repite en cada página) ──────────────────────────────
  band: {
    paddingTop: 26,
    paddingBottom: 14,
    paddingHorizontal: 36,
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "flex-end",
  },
  bandRule: {
    marginHorizontal: 36,
    height: 0.75,
    backgroundColor: PDF_COLORS.border,
    flexDirection: "row",
  },
  bandAccentLine: {
    width: 56,
    height: 2.5,
    marginTop: -0.9,
    borderRadius: 2,
    backgroundColor: PDF_COLORS.bandAccent,
  },
  logoBadge: {
    width: 38,
    height: 38,
    borderRadius: 9,
    backgroundColor: PDF_COLORS.light,
    borderWidth: 0.75,
    borderColor: PDF_COLORS.border,
    borderStyle: "solid",
    alignItems: "center",
    justifyContent: "center",
    padding: 4,
  },
  logoImg: {
    width: 28,
    height: 28,
    objectFit: "contain",
  },
  bandTextWrap: {
    marginLeft: 11,
  },
  bandHotel: {
    fontSize: 7,
    fontFamily: "Helvetica-Bold",
    color: PDF_COLORS.muted,
    textTransform: "uppercase",
    letterSpacing: 0.8,
    marginBottom: 3,
  },
  bandDoc: {
    fontSize: 17,
    fontFamily: "Helvetica-Bold",
    color: PDF_COLORS.ink,
  },
  bandSubtitle: {
    fontSize: 8.5,
    color: PDF_COLORS.muted,
    marginTop: 3,
  },
  bandMetaWrap: {
    alignItems: "flex-end",
  },
  bandMeta: {
    fontSize: 7.3,
    color: PDF_COLORS.muted,
    marginBottom: 2,
  },
  bandMetaStrong: {
    fontSize: 7.3,
    color: PDF_COLORS.ink,
    fontFamily: "Helvetica-Bold",
  },

  // ── Tarjetas de resumen (etiqueta arriba, cifra abajo, franja de tono) ──
  summaryRow: {
    flexDirection: "row",
    gap: 8,
    marginBottom: 12,
  },
  summaryCard: {
    flex: 1,
    flexDirection: "column-reverse",
    justifyContent: "flex-end",
    backgroundColor: PDF_COLORS.white,
    borderWidth: 0.75,
    borderColor: PDF_COLORS.border,
    borderStyle: "solid",
    borderBottomWidth: 3,
    borderBottomColor: PDF_TONES.info,
    borderRadius: 8,
    paddingTop: 9,
    paddingBottom: 8,
    paddingHorizontal: 10,
  },
  summaryValue: {
    fontSize: 16,
    fontFamily: "Helvetica-Bold",
    color: PDF_COLORS.ink,
    marginTop: 4,
  },
  summaryLabel: {
    fontSize: 6.3,
    fontFamily: "Helvetica-Bold",
    color: PDF_COLORS.muted,
    textTransform: "uppercase",
    letterSpacing: 0.5,
  },
  summaryCaption: {
    fontSize: 6.8,
    color: PDF_COLORS.muted,
    marginTop: 2,
  },

  // ── Franja de datos del reporte (departamento, semana, zona…) ─────────

  // ── Tabla ──────────────────────────────────────────────────────────
  tableHeader: {
    flexDirection: "row",
    backgroundColor: PDF_COLORS.light,
    borderWidth: 0.75,
    borderColor: PDF_COLORS.border,
    borderStyle: "solid",
    borderRadius: 6,
    paddingVertical: 6.5,
    paddingHorizontal: 6,
    marginBottom: 1,
  },
  tableHeaderText: {
    fontSize: 6.3,
    fontFamily: "Helvetica-Bold",
    color: PDF_COLORS.muted,
    textTransform: "uppercase",
    letterSpacing: 0.4,
  },
  tableRow: {
    flexDirection: "row",
    alignItems: "center",
    paddingVertical: 7,
    paddingHorizontal: 6,
    borderBottomWidth: 0.6,
    borderBottomColor: PDF_COLORS.divider,
  },
  tableRowAlt: {
    flexDirection: "row",
    alignItems: "center",
    paddingVertical: 7,
    paddingHorizontal: 6,
    borderBottomWidth: 0.6,
    borderBottomColor: PDF_COLORS.divider,
  },
  cell: { fontSize: 7.8, color: "#334155" },
  cellBold: { fontSize: 7.8, fontFamily: "Helvetica-Bold", color: PDF_COLORS.ink },
  cellMuted: { fontSize: 7.2, color: PDF_COLORS.muted },
  cellDescTitle: { fontSize: 7.9, fontFamily: "Helvetica-Bold", color: "#1e293b" },
  cellDescSub: { fontSize: 6.8, color: PDF_COLORS.muted, marginTop: 1.5 },
  badge: {
    fontSize: 6.6,
    fontFamily: "Helvetica-Bold",
    paddingHorizontal: 6,
    paddingVertical: 2,
    borderRadius: 8,
    textAlign: "center",
  },

  // ── Cajas auxiliares (filtros aplicados, etc.) ────────────────────
  filterBox: {
    backgroundColor: PDF_COLORS.light,
    borderWidth: 0.75,
    borderColor: PDF_COLORS.border,
    borderStyle: "solid",
    borderRadius: 8,
    padding: 9,
    marginBottom: 14,
  },
  filterTitle: {
    fontSize: 6.3,
    fontFamily: "Helvetica-Bold",
    color: PDF_COLORS.muted,
    textTransform: "uppercase",
    letterSpacing: 0.5,
    marginBottom: 4,
  },
  filterText: {
    fontSize: 8,
    color: "#475569",
  },

  // ── Pie de página ──────────────────────────────────────────────────
  footer: {
    position: "absolute",
    bottom: 18,
    left: 36,
    right: 36,
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
    borderTopWidth: 0.75,
    borderTopColor: PDF_COLORS.border,
    borderTopStyle: "solid",
    paddingTop: 7,
  },
  footerText: { fontSize: 6.8, color: PDF_COLORS.muted },
  footerPage: { fontSize: 6.8, color: PDF_COLORS.ink, fontFamily: "Helvetica-Bold" },
  footerPowered: { fontSize: 6.8, color: PDF_COLORS.faint },
});

export const badgeStyleFor = (kind: "success" | "warning" | "danger" | "gray" | "info") => {
  const map = {
    success: { color: PDF_COLORS.success, backgroundColor: PDF_COLORS.successBg },
    warning: { color: PDF_COLORS.warning, backgroundColor: PDF_COLORS.warningBg },
    danger: { color: PDF_COLORS.danger, backgroundColor: PDF_COLORS.dangerBg },
    gray: { color: PDF_COLORS.gray, backgroundColor: PDF_COLORS.grayBg },
    info: { color: "#1d4ed8", backgroundColor: "#dbeafe" },
  } as const;
  return [pdfTheme.badge, map[kind]];
};
