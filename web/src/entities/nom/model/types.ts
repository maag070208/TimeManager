/** Tipos del módulo NOM (registro de jornada LFT 2027 + NOM-037 teletrabajo). */

/**
 * Origen de una checada propia: reloj (`CLOCK`), evento de acceso (`ACCESS`) o
 * checada remota. El API nuevo distingue `WEB`/`APP`; `REMOTE` se conserva para
 * sesiones y respuestas anteriores al flujo unificado.
 */
export type PunchSource = "CLOCK" | "ACCESS" | "REMOTE" | "WEB" | "APP";

/** ¿La checada se registró desde la web, la app o el flujo remoto anterior? */
export const isRemotePunchSource = (source: PunchSource): boolean =>
  source === "REMOTE" || source === "WEB" || source === "APP";

export type PunchType = "ENTRY" | "EXIT" | "LUNCH_START" | "LUNCH_END";
export type RemoteWorkMode = "PRESENCIAL" | "HIBRIDO" | "REMOTO" | "CAMPO";

/** Cómo va el día de la persona contra su horario (`GET /nom/me/today`). */
export interface MyToday {
  date: string;
  schedule: { name: string; shift: string | null; entryToleranceMin: number } | null;
  restDay: boolean;
  entryAt: string | null;
  lateMinutes: number;
}

export interface MyPunch {
  id: string;
  source: PunchSource;
  type: PunchType | null;
  occurredAt: string;
  method: string;
  clockSerial: string | null;
  latitude?: number | null;
  longitude?: number | null;
}

export interface RemotePunchResult {
  created: boolean;
  punch: {
    id: string;
    type: PunchType;
    /** Canal de origen de la checada remota: web o app móvil. */
    source: "WEB" | "APP";
    workMode: RemoteWorkMode;
    occurredAt: string;
    clientReportedAt: string | null;
    latitude: number | null;
    longitude: number | null;
    note: string | null;
    createdAt: string;
  };
}

export interface TeleworkPolicyTexts {
  teleworkPolicy: string | null;
  disconnectPolicy: string | null;
  /** Equipo e insumos que entrega la empresa (NOM-037). */
  equipmentPolicy?: string | null;
  /** Retorno a presencial, incluido el mecanismo por violencia familiar (NOM-037). */
  returnToOfficePolicy?: string | null;
  privacyNotice: string | null;
  policyVersion: number;
  privacyNoticeVersion: number;
  policiesUpdatedAt: string | null;
}

export type TeleworkMode = "REMOTO" | "HIBRIDO" | "CAMPO";
export type TeleworkStatus = "ACTIVE" | "ENDED";
export type TeleworkChecklistKind = "INITIAL" | "PERIODIC";

export interface TeleworkRegistration {
  id: string;
  userId: string;
  userName: string | null;
  email: string | null;
  employeeNumber: string | null;
  mode: TeleworkMode;
  status: TeleworkStatus;
  homeAddress: string | null;
  startedAt: string;
  endedAt: string | null;
  consentAcceptedAt: string | null;
  consentPolicyVersion: number | null;
  consentPrivacyVersion: number | null;
  notes: string | null;
  lastChecklist: { kind: TeleworkChecklistKind; completedAt: string } | null;
  nextPeriodicDueAt: string | null;
}

export interface TeleworkChecklist {
  id: string;
  registrationId: string;
  userId: string;
  userName: string | null;
  kind: TeleworkChecklistKind;
  answers: Record<string, "YES" | "NO">;
  completedAt: string;
}

export interface MeTelework {
  registration: TeleworkRegistration | null;
  policy: TeleworkPolicyTexts;
  remotePunchEnabled: boolean;
  /** Canales de checada contratados por el cliente (WEB/APP/CLOCK). */
  punchChannels: Array<"WEB" | "APP" | "CLOCK">;
  /** ¿Esta persona puede checar desde la web? */
  canPunchWeb: boolean;
  /** ¿Esta persona puede checar desde la app? */
  canPunchApp: boolean;
  /** Solo checa desde su teléfono registrado; la web no checa. */
  deviceRequired?: boolean;
  /** ¿Puede checar por algún canal remoto? (compatibilidad). */
  canPunchRemote: boolean;
  remoteGeolocationEnabled: boolean;
  /** Apagada, la checada web solo registra entrada y salida. */
  lunchPunchEnabled: boolean;
  /** Sin acuerdo de método aceptado que incluya REMOTE, el API rechaza la checada. */
  remoteAgreementRequired?: boolean;
  /** Lo exige el cliente y esta persona aún no lo acepta (lo usa la app móvil). */
  remoteAgreementPending?: boolean;
  checklistTemplate: { version: number; items: string[] };
  lastChecklist: TeleworkChecklist | null;
  nextPeriodicDueAt: string | null;
  consentCurrent: boolean;
  pendingConsent: boolean;
}

export type OutOfHoursChannel = "CALL" | "MESSAGE" | "EMAIL" | "OTHER";

export interface OutOfHoursContact {
  id: string;
  userId: string;
  userName: string | null;
  contactedAt: string;
  channel: OutOfHoursChannel;
  reason: string;
  notifiedEmployee: boolean;
  createdAt: string;
}

/** Acuerdo del método de registro (R-01, prueba plena). */
export interface RecordAgreement {
  id: string;
  methods: string[];
  roundingPolicy: string | null;
  correctionRules: string | null;
  textVersion: number;
  acceptedAt: string | null;
  acceptedHash: string | null;
  employerAcceptedAt?: string | null;
  employerAcceptedHash?: string | null;
}

export interface RecordAgreementProposal {
  methods: string[];
  text: string;
  roundingPolicy: string | null;
  correctionRules: string | null;
}

/** Conformidad periódica con el resumen de jornada (R-01). */
/** Horas de la persona en una semana laboral del cliente (rango local inclusivo). */
export interface MyWeek {
  periodStart: string;
  periodEnd: string;
  workedMin: number;
  extraMin: number;
  days: Array<{ date: string; workedMin: number }>;
}

/** Semana en curso (informativa) y última semana cerrada (la que se confirma). */
export interface MyWeeks {
  current: MyWeek;
  previous: MyWeek;
}

export interface WorkRecordAcknowledgment {
  id: string;
  periodStart: string;
  periodEnd: string;
  summaryHash: string;
  status: "PENDING" | "ACCEPTED" | "DISCREPANCY";
  acceptedAt: string | null;
  discrepancyNote: string | null;
}

/** Solicitud previa de horas extra (F3/1.5). */
export interface OvertimeRequestRow {
  id: string;
  reason: string;
  plannedMin: number;
  days: string[];
  status: "PENDING" | "ACCEPTED" | "REJECTED" | "CANCELLED";
  workerNote: string | null;
  workerDecidedAt: string | null;
  createdAt: string;
}

export interface LeaveType {
  id: string;
  key: string;
  name: string;
  kind: "VACATION" | "PAID_LEAVE" | "UNPAID_LEAVE" | "SICK_LEAVE" | "OTHER";
  paid: boolean;
}

export interface LeaveBalance {
  entitlementDays: number;
  usedDays: number;
  pendingDays: number;
  availableDays: number;
}

export interface LeaveRequestRow {
  id: string;
  type: LeaveType;
  startDate: string;
  endDate: string;
  days: number;
  status: "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED";
  reason: string | null;
  decisionNote: string | null;
  user?: { name: string; employeeNumber: string | null } | null;
}

export interface DistributionAgreement {
  id: string;
  userId: string | null;
  scheduleId: string | null;
  kind: "INDIVIDUAL" | "COLECTIVO";
  party: "WORKER" | "UNION";
  effectiveFrom: string;
  effectiveTo: string | null;
  evidenceText: string;
  /** Art. 64 LFT: no puede salir a comer, su comida cuenta como trabajada. */
  mealCountsAsWorked?: boolean;
  acceptedAt: string | null;
  createdById: string | null;
  user?: { name: string; employeeNumber: string | null } | null;
  acceptedBy?: { name: string } | null;
}

export type GroupAgreementKind = "REGLAMENTO_INTERIOR" | "CONTRATO_COLECTIVO" | "CONVENIO_SINDICAL";

export const GROUP_AGREEMENT_KIND_LABEL: Record<GroupAgreementKind, string> = {
  REGLAMENTO_INTERIOR: "Reglamento interior de trabajo",
  CONTRATO_COLECTIVO: "Contrato colectivo",
  CONVENIO_SINDICAL: "Convenio con el sindicato",
};

/** Acuerdo de grupo: documento de la empresa ligado a horarios; nadie lo acepta por clic. */
export interface GroupAgreement {
  id: string;
  kind: GroupAgreementKind;
  title: string;
  summary: string;
  reference: string | null;
  distributesHours: boolean;
  mealCountsAsWorked: boolean;
  effectiveFrom: string;
  effectiveTo: string | null;
  schedules: Array<{ id: string; name: string }>;
  documentName: string | null;
  hasDocument: boolean;
  createdAt: string;
  createdBy?: { name: string } | null;
}

export interface GroupAgreementInput {
  kind: GroupAgreementKind;
  title: string;
  summary: string;
  reference?: string | null;
  distributesHours: boolean;
  mealCountsAsWorked: boolean;
  effectiveFrom: string;
  effectiveTo?: string | null;
  scheduleIds: string[];
}

export type MyDistributionAgreement = Pick<
  DistributionAgreement,
  "id" | "kind" | "party" | "effectiveFrom" | "effectiveTo" | "evidenceText" | "mealCountsAsWorked" | "acceptedAt"
>;

export interface RecordAgreementAdmin extends RecordAgreement {
  userId: string;
  user?: { name: string; employeeNumber: string | null } | null;
}

/** Corrección de una checada: quién la pidió, por qué y quién la decidió. */
export interface PunchAdjustment {
  id: string;
  /** `MISSING`: checada olvidada; `punchId` es el marcaje creado al aprobarse. */
  targetType: "CLOCK" | "REMOTE" | "ACCESS" | "MISSING";
  punchId: string | null;
  status: "PENDING" | "APPROVED" | "REJECTED";
  reason: string;
  previousState: Record<string, unknown>;
  newState: Record<string, unknown>;
  requestedById: string;
  requestedByName: string | null;
  createdAt: string;
  decidedById: string | null;
  decidedByName: string | null;
  decidedAt: string | null;
  decisionNote: string | null;
}

export interface PunchAuditEntry {
  id: string;
  action: string;
  userName: string | null;
  createdAt: string;
}

/** Historial de una checada: original inmutable, valor vigente, correcciones y bitácora. */
export interface PunchHistory {
  punch: { id: string; clockSerial: string; employeeNumber: string; name: string; method: string; occurredAt: string };
  effective: { occurredAt: string; method: string; appliedAdjustmentIds: string[] };
  adjustments: PunchAdjustment[];
  audit: PunchAuditEntry[];
}

/** Aviso de privacidad del cliente visto por la persona (`GET /nom/me/privacy`). */
export interface MyPrivacyNotice {
  /** `null`: el cliente aún no publica su aviso. */
  notice: string | null;
  version: number;
  accepted: boolean;
  acceptedAt: string | null;
}

/** Quién aceptó la versión vigente del aviso (`GET /nom/privacy/consents`). */
export interface PrivacyConsentSummary {
  notice: string | null;
  version: number;
  updatedAt: string | null;
  accepted: number;
  pending: number;
  people: Array<{ userId: string; name: string; employeeNumber: string | null; acceptedAt: string | null }>;
}

/** Teléfono registrado de una persona para checar desde la app. */
export interface UserDevice {
  id: string;
  status: "ACTIVE" | "PENDING" | "REVOKED";
  platform: "ANDROID" | "IOS" | string;
  model: string | null;
  biometric: boolean;
  createdAt: string;
  decidedAt: string | null;
  lastUsedAt: string | null;
}

export interface UserDevices {
  /** Solo checa desde su teléfono activo, con huella o Face ID. */
  required: boolean;
  devices: UserDevice[];
}
