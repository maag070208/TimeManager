import { useCallback, useEffect, useState } from "react";
import { nomApi } from "@entities/nom";
import type {
  MyDistributionAgreement,
  MyPrivacyNotice,
  MyWeeks,
  OvertimeRequestRow,
  RecordAgreement,
  WorkRecordAcknowledgment, GroupAgreement } from "@entities/nom";
import { usePortalToast } from "./usePortalToast";
import { errorMessage } from "@shared/api/errors";

/**
 * Prueba plena (R-01) y consentimiento de horas extra (F3/1.5) desde el portal
 * del trabajador: acepta método de registro, confirma su semana y responde
 * solicitudes de extra.
 */
export const useWorkerCompliance = () => {
  const [agreement, setAgreement] = useState<RecordAgreement | null>(null);
  const [proposal, setProposal] = useState<{ methods: string[]; text: string; roundingPolicy: string | null; correctionRules: string | null } | null>(null);
  const [acknowledgments, setAcknowledgments] = useState<WorkRecordAcknowledgment[]>([]);
  const [scheduleAgreements, setScheduleAgreements] = useState<MyDistributionAgreement[]>([]);
  const [groupAgreements, setGroupAgreements] = useState<GroupAgreement[]>([]);
  const [requests, setRequests] = useState<OvertimeRequestRow[]>([]);
  const [privacy, setPrivacy] = useState<MyPrivacyNotice | null>(null);
  const [weeks, setWeeks] = useState<MyWeeks | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const done = usePortalToast();

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [nextProposal, nextAgreement, nextAcknowledgments, nextRequests, nextScheduleAgreements, nextPrivacy, nextWeeks, nextGroups] = await Promise.all([
        nomApi.recordProposal(),
        nomApi.myRecordAgreement(),
        nomApi.myRecordAcknowledgments(),
        nomApi.myOvertimeRequests(),
        nomApi.myDistributionAgreements(),
        nomApi.myPrivacy(),
        nomApi.myWeeks(),
        nomApi.myGroupAgreements(),
      ]);
      setGroupAgreements(nextGroups);
      setWeeks(nextWeeks);
      setPrivacy(nextPrivacy);
      setProposal(nextProposal);
      setAgreement(nextAgreement);
      setAcknowledgments(nextAcknowledgments);
      setRequests(nextRequests);
      setScheduleAgreements(nextScheduleAgreements);
    } catch (cause) {
      setError(errorMessage(cause, "No se pudo cargar tu registro."));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const run = async (key: string, action: () => Promise<void>) => {
    setBusy(key);
    setError(null);
    try {
      await action();
      await load();
    } catch (cause) {
      setError(errorMessage(cause, "No se pudo completar la acción."));
    } finally {
      setBusy(null);
    }
  };

  /** No recarga el portal: la respuesta ya trae el acuerdo aceptado. */
  const acceptAgreement = async (): Promise<boolean> => {
    setBusy("agreement");
    setError(null);
    try {
      setAgreement(
        await nomApi.acceptRecordAgreement({
          methods: proposal?.methods ?? ["CLOCK", "REMOTE"],
          roundingPolicy: "Minutos exactos; el redondeo es solo para nómina",
          correctionRules: "Toda corrección pasa por ajuste documentado y aprobado",
        })
      );
      done("agreement");
      return true;
    } catch (cause) {
      setError(errorMessage(cause, "No se pudo completar la acción."));
      return false;
    } finally {
      setBusy(null);
    }
  };

  const acceptScheduleAgreement = (id: string) =>
    run(`schedule-${id}`, async () => {
      await nomApi.acceptDistributionAgreement(id);
      done("scheduleAgreement");
    });

  /** Se confirma la última semana cerrada: una semana a medias no se da por buena. */
  const acknowledge = (accept: boolean, note?: string) =>
    run(accept ? "ack" : "discrepancy", async () => {
      if (!weeks) return;
      const { periodStart, periodEnd } = weeks.previous;
      await nomApi.acknowledgeRecord({ periodStart, periodEnd, accept, note: note ?? null });
      done(accept ? "weekConfirmed" : "weekDiscrepancy");
    });

  const decideRequest = (id: string, accept: boolean) =>
    run(`request-${id}`, async () => {
      await nomApi.decideOvertimeRequest(id, { accept });
      done(accept ? "overtimeAccepted" : "overtimeRejected");
    });

  /** Acepta la versión del aviso que la persona leyó; la respuesta ya trae el estado nuevo. */
  const acceptPrivacy = async (): Promise<boolean> => {
    if (!privacy) return false;
    setBusy("privacy");
    setError(null);
    try {
      setPrivacy(await nomApi.acceptPrivacy(privacy.version));
      done("privacy");
      return true;
    } catch (cause) {
      setError(errorMessage(cause, "No se pudo guardar tu aceptación."));
      await load();
      return false;
    } finally {
      setBusy(null);
    }
  };

  /** Conformidad ya respondida de la última semana cerrada, si existe: no se vuelve a pedir. */
  const weekAck = weeks
    ? acknowledgments.find((row) => row.periodStart.slice(0, 10) === weeks.previous.periodStart && row.status !== "PENDING") ?? null
    : null;

  return {
    agreement,
    weeks,
    weekAck,
    proposal,
    acknowledgments,
    requests,
    scheduleAgreements,
    groupAgreements,
    privacy,
    loading,
    busy,
    error,
    acceptAgreement,
    acceptScheduleAgreement,
    acceptPrivacy,
    acknowledge,
    decideRequest,
    refresh: load,
  };
};
