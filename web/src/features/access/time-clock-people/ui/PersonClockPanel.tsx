import { useCallback, useEffect, useMemo, useState } from "react";
import { ContentSkeleton } from "@shared/ui/content-skeleton";
import { DataTable } from "@shared/ui/data-table";
import { useTranslation } from "react-i18next";
import { FaClock, FaFingerprint, FaIdCard, FaUserCheck } from "react-icons/fa";
import { LuX } from "react-icons/lu";
import { dateLocale } from "@shared/i18n/format";
import { timeClockApi, type TimeClockPersonDetail, type TimeClockPunch } from "@entities/time-clock";
import { ITButton, ITText, ITFlex, ITStack } from "@axzydev/axzy_ui_system";
import type { Column } from "@axzydev/axzy_ui_system";
import { makeClientTableFetch } from "@shared/api/clientTable";
import { BentoKpiGrid } from "@shared/ui/bento-filter-cards";
import { errorMessage } from "@shared/api/errors";

interface Props {
  clockSerial: string;
  employeeNumber: string;
  /** Permite quitar tarjetas (escribe en el reloj; la API aplica su candado). */
  editable?: boolean;
  onChanged?: () => void;
  /** Contenido de la columna izquierda (el panel de huellas), junto a las checadas. */
  aside?: React.ReactNode;
}

/**
 * Datos de la persona en un reloj, sin repetir lo que ya muestra el encabezado de la ficha
 * (foto, nombre y número): indicadores, vínculo, tarjetas y huellas.
 */
export default function PersonClockPanel({ clockSerial, employeeNumber, editable = false, onChanged, aside }: Props) {
  const { t } = useTranslation("time-clock");
  const [detail, setDetail] = useState<TimeClockPersonDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [punches, setPunches] = useState<TimeClockPunch[] | null>(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(() => {
    timeClockApi
      .personDetail(clockSerial, employeeNumber)
      .then((d) => {
        setDetail(d);
        setError(null);
      })
      .catch((e: unknown) => setError(errorMessage(e, t("employeeClock.summary.error"))));
  }, [clockSerial, employeeNumber, t]);

  useEffect(() => {
    load();
  }, [load]);

  // Checadas de esta persona (todas las de ese número, más recientes primero).
  useEffect(() => {
    let cancelled = false;
    timeClockApi
      .table({ page: 1, limit: 30, filters: { employeeNumber }, sort: { key: "occurredAt", direction: "desc" } })
      .then((r) => !cancelled && setPunches(r.data))
      .catch(() => !cancelled && setPunches([]));
    return () => {
      cancelled = true;
    };
  }, [employeeNumber]);

  const write = async (action: () => Promise<unknown>, failMessage: string, after?: () => void) => {
    setBusy(true);
    setError(null);
    try {
      await action();
      after?.();
      load();
      onChanged?.();
    } catch (e) {
      setError(errorMessage(e, failMessage));
    } finally {
      setBusy(false);
    }
  };

  const punchesFetch = useMemo(
    () => makeClientTableFetch<TimeClockPunch>(() => Promise.resolve(punches ?? [])),
    [punches]
  );

  const punchColumns: Column<TimeClockPunch>[] = [
    {
      key: "occurredAt",
      label: t("person.punchDate"),
      type: "string",
      width: "40%",
      sortable: true,
      render: (p) => (
        <ITText className="text-[12px] text-slate-700">
          {new Date(p.occurredAt).toLocaleDateString(dateLocale(), { day: "2-digit", month: "short", year: "numeric" })}
        </ITText>
      ),
    },
    {
      key: "hour",
      label: t("person.punchTime"),
      type: "string",
      width: 110,
      sortable: false,
      render: (p) => (
        <ITText className="text-[12px] font-semibold tabular-nums text-slate-700">
          {new Date(p.occurredAt).toLocaleTimeString(dateLocale(), { hour: "2-digit", minute: "2-digit" })}
        </ITText>
      ),
    },
    {
      key: "method",
      label: t("person.punchMethod"),
      type: "string",
      width: 120,
      sortable: false,
      render: (p) => (
        <ITText as="span" className="rounded-full border border-slate-200 px-2.5 py-0.5 text-[11px] font-medium text-slate-700">
          {t(`methods.${p.method}`, { defaultValue: p.method })}
        </ITText>
      ),
    },
  ];

  if (error && !detail) return <ITText role="alert" className="text-sm text-red-600">{error}</ITText>;
  if (!detail) return <ContentSkeleton size="sm" />;

  return (
    <ITStack spacing={5}>
      {error && <ITText role="alert" className="text-sm text-red-600">{error}</ITText>}
      <BentoKpiGrid
        items={[
          { id: "faces", label: t("employeeClock.tiles.faces"), value: detail.faces.count, tone: "info", icon: <FaUserCheck size={13} /> },
          { id: "fingers", label: t("employeeClock.tiles.fingers"), value: detail.fingerprints.length, icon: <FaFingerprint size={13} /> },
          { id: "cards", label: t("employeeClock.tiles.cards"), value: detail.cards.length, icon: <FaIdCard size={13} /> },
          { id: "punches", label: t("employeeClock.tiles.punches"), value: detail.punchesToday, tone: "success", icon: <FaClock size={13} /> },
        ]}
      />

      {detail.cards.length > 0 && (
        <section>
          <ITText as="h4" className="mb-2 text-xs font-bold text-slate-500">{t("person.cards")}</ITText>
          <ITFlex wrap="wrap" gap={2}>
            {detail.cards.map((c) => (
              <ITText as="span" key={c} className="inline-flex items-center gap-2 rounded-full border border-slate-200 px-3 py-1 font-mono text-xs text-slate-800">
                {c}
                {editable && (
                  <ITButton
                    variant="text"
                    color="danger"
                    className="tm-icon-button"
                    ariaLabel={t("people.actions.removeCard")}
                    title={t("people.actions.removeCard")}
                    disabled={busy}
                    onClick={() => void write(() => timeClockApi.peopleRemoveCard(clockSerial, c), t("people.errors.removeCard"))}
                  >
                    <LuX size={13} />
                  </ITButton>
                )}
              </ITText>
            ))}
          </ITFlex>
        </section>
      )}

      <div className="grid grid-cols-1 items-start gap-6 md:!grid-cols-2">
        <ITFlex className="min-w-0">{aside}</ITFlex>
        <section className="min-w-0 rounded-2xl border border-slate-200 bg-[var(--it-card-bg)] p-3">
          <ITFlex align="center" justify="between" className="mb-2 px-1">
            <ITText as="h4" className="text-sm font-semibold text-slate-700">{t("person.punches")}</ITText>
            <ITText as="span" className="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-bold text-slate-600">
              {punches?.length ?? 0}
            </ITText>
          </ITFlex>
          <DataTable showViewToggle={false} defaultItemsPerPage={50} itemsPerPageOptions={[25, 50, 100]} layout="fixed" density="compact" virtualized virtualizedMaxHeight={400} rowHeight={50}
            columns={punchColumns as unknown as Column<Record<string, unknown>>[]}
            refreshOn={punches}
            fetchData={punchesFetch as never}
          />
        </section>
      </div>
    </ITStack>
  );
}
