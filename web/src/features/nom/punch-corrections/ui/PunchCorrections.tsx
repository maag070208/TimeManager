import { useCallback, useEffect, useMemo, useState } from "react";
import { ITAlert, ITBadget, ITButton, ITCard, ITDialog, ITText, ITTextarea, type Column, type ITDataTableFetchParams, type ITDataTableResponse } from "@axzydev/axzy_ui_system";
import { LuCheck, LuHistory, LuX } from "react-icons/lu";
import { nomApi, type PunchAdjustment, type PunchHistory } from "@entities/nom";
import { useTenantTimezone } from "@entities/user";
import { ContentSkeleton } from "@shared/ui/content-skeleton";
import { DialogHeader } from "@shared/ui/dialog-header";
import { TicState } from "@shared/ui/tic";
import { DataTable } from "@shared/ui/data-table";
import { RowAction } from "@shared/ui/row-action";
import { TabBar } from "@shared/ui/tab-bar";
import { errorMessage } from "@shared/api/errors";

const STATUS: Record<PunchAdjustment["status"], { label: string; color: "warning" | "success" | "danger" }> = {
  PENDING: { label: "Por revisar", color: "warning" },
  APPROVED: { label: "Aprobada", color: "success" },
  REJECTED: { label: "Rechazada", color: "danger" },
};

const MISSING_LABEL: Record<string, string> = {
  ENTRY: "Entrada",
  LUNCH_START: "Salida a comer",
  LUNCH_END: "Regreso de comer",
  EXIT: "Salida",
};

const AUDIT_LABEL: Record<string, string> = {
  REMOTE_PUNCH_RECORDED: "Checada registrada",
  PUNCH_ADJUSTMENT_REQUESTED: "Corrección solicitada",
  PUNCH_ADJUSTMENT_APPROVED: "Corrección aprobada",
  PUNCH_ADJUSTMENT_REJECTED: "Corrección rechazada",
  PUNCH_DISCREPANCY_REPORTED: "Discrepancia reportada",
  MISSING_PUNCH_REQUESTED: "Checada olvidada solicitada",
};

const RESEQUENCE_PREFIX = "Reacomodo automático";

type Filter = "PENDING" | "APPROVED" | "REJECTED" | "ALL";

interface Props {
  /** Avisa cuántas correcciones siguen pendientes. */
  onPendingChange?: (count: number) => void;
  onDone: (message: string) => void;
}

/**
 * Correcciones de checadas para RH, en tabla: lo que reportó el personal,
 * aprobar o rechazar con nota, y el historial de cada checada (original
 * inmutable, valor vigente y bitácora).
 */
export const PunchCorrections = ({ onPendingChange, onDone }: Props) => {
  const timezone = useTenantTimezone();
  const when = (iso: unknown) =>
    typeof iso === "string"
      ? new Date(iso).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short", timeZone: timezone })
      : "—";
  const [rows, setRows] = useState<PunchAdjustment[] | null>(null);
  const [filter, setFilter] = useState<Filter>("PENDING");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [rejecting, setRejecting] = useState<PunchAdjustment | null>(null);
  const [note, setNote] = useState("");
  const [history, setHistory] = useState<PunchHistory | "loading" | null>(null);

  const load = useCallback(async () => {
    try {
      const next = await nomApi.adjustments();
      setRows(next);
      onPendingChange?.(next.filter((row) => row.status === "PENDING").length);
    } catch (cause) {
      setRows([]);
      setError(errorMessage(cause, "No se pudieron cargar las correcciones."));
    }
  }, [onPendingChange]);

  useEffect(() => {
    void load();
  }, [load]);

  const visible = useMemo(
    () => (rows ?? []).filter((row) => filter === "ALL" || row.status === filter),
    [rows, filter]
  );

  const decide = async (row: PunchAdjustment, approve: boolean) => {
    setBusy(row.id);
    setError(null);
    try {
      await nomApi.decideAdjustment(row.id, approve, note.trim() || undefined);
      setRejecting(null);
      setNote("");
      onDone(approve ? "Corrección aprobada." : "Corrección rechazada.");
      await load();
    } catch (cause) {
      setError(errorMessage(cause, "No se pudo guardar la decisión."));
    } finally {
      setBusy(null);
    }
  };

  const openHistory = async (punchId: string) => {
    setHistory("loading");
    try {
      setHistory(await nomApi.punchHistory(punchId));
    } catch (cause) {
      setHistory(null);
      setError(errorMessage(cause, "No se pudo cargar el historial."));
    }
  };

  const whatOf = (row: PunchAdjustment) => {
    if (row.targetType === "MISSING") return `Olvidó checar: ${MISSING_LABEL[String(row.newState.type)] ?? "checada"}`;
    if (row.reason.startsWith(RESEQUENCE_PREFIX)) {
      return `Reacomodo: ahora cuenta como ${MISSING_LABEL[String(row.newState.type)] ?? "otra checada"}`;
    }
    return "Hora equivocada";
  };

  const columns: Column<PunchAdjustment & Record<string, unknown>>[] = [
    {
      key: "requestedByName",
      label: "Persona",
      type: "string",
      render: (row) => <ITText className="font-semibold !text-[12.5px]">{row.requestedByName ?? "—"}</ITText>,
    },
    {
      key: "targetType",
      label: "Qué pasó",
      type: "string",
      render: (row) => (
        <div className="flex flex-col">
          <ITText className="!text-[12.5px] font-semibold">{whatOf(row)}</ITText>
          <ITText muted className="!text-[11.5px]">{row.reason}</ITText>
        </div>
      ),
    },
    {
      key: "previousState",
      label: "Checada original",
      type: "string",
      width: 170,
      render: (row) => <span className="text-[12px] tabular-nums">{row.targetType === "MISSING" ? "No hubo" : when(row.previousState.occurredAt)}</span>,
    },
    {
      key: "newState",
      label: "Hora que pide",
      type: "string",
      width: 170,
      render: (row) => <span className="text-[12px] font-semibold tabular-nums">{when(row.newState.occurredAt)}</span>,
    },
    {
      key: "createdAt",
      label: "Pedida el",
      type: "string",
      width: 160,
      render: (row) => <span className="text-[12px] tabular-nums text-slate-500">{when(row.createdAt)}</span>,
    },
    {
      key: "status",
      label: "Estado",
      type: "string",
      width: 170,
      render: (row) => (
        <div className="flex flex-col items-start gap-0.5">
          <ITBadget color={STATUS[row.status].color} size="sm">{STATUS[row.status].label}</ITBadget>
          {row.decidedAt && (
            <ITText muted className="!text-[11px]">
              {row.decidedByName ?? "—"}
              {row.decisionNote ? ` · ${row.decisionNote}` : ""}
            </ITText>
          )}
        </div>
      ),
    },
    {
      key: "actions",
      label: "",
      type: "actions",
      width: 130,
      actions: (row) => (
        <div className="flex items-center justify-end gap-1">
          {row.status === "PENDING" && (
            <>
              <RowAction icon={<LuCheck size={14} />} label="Aprobar" tone="success" disabled={busy !== null} onClick={() => void decide(row, true)} />
              <RowAction icon={<LuX size={14} />} label="Rechazar" tone="danger" disabled={busy !== null} onClick={() => { setRejecting(row); setNote(""); }} />
            </>
          )}
          {row.punchId && <RowAction icon={<LuHistory size={14} />} label="Ver historial" tone="secondary" onClick={() => row.punchId && void openHistory(row.punchId)} />}
        </div>
      ),
    },
  ];

  const fetchRows = async (params: ITDataTableFetchParams): Promise<ITDataTableResponse<PunchAdjustment & Record<string, unknown>>> => {
    const start = (params.page - 1) * params.limit;
    return { data: visible.slice(start, start + params.limit) as Array<PunchAdjustment & Record<string, unknown>>, total: visible.length };
  };

  if (rows === null) return <ContentSkeleton />;

  const count = (status: PunchAdjustment["status"]) => rows.filter((row) => row.status === status).length;

  return (
    <>
      <ITAlert variant="info">
        La checada original nunca se modifica. Una corrección aprobada cambia la hora que cuenta para la jornada y queda
        registrado quién la pidió, quién la aprobó y por qué. Si una checada olvidada cambia el orden del día, las demás se
        reacomodan solas (por ejemplo, la «entrada» de la tarde pasa a ser la salida).
      </ITAlert>
      {error && <ITAlert variant="error" dismissible onDismiss={() => setError(null)}>{error}</ITAlert>}
      <ITCard contentClassName="!p-5">
        <div className="mb-3">
          <TabBar
            items={[
              { id: "PENDING", label: "Por revisar", count: count("PENDING") },
              { id: "APPROVED", label: "Aprobadas", count: count("APPROVED") },
              { id: "REJECTED", label: "Rechazadas", count: count("REJECTED") },
              { id: "ALL", label: "Todas", count: rows.length },
            ]}
            value={filter}
            onChange={setFilter}
          />
        </div>
        {visible.length === 0 ? (
          <TicState
            kind="empty"
            size="sm"
            title={filter === "PENDING" ? "Nada por revisar" : "Sin correcciones"}
            description="Cuando alguien reporte desde Mi jornada que una checada salió mal, aparecerá aquí."
          />
        ) : (
          <DataTable<PunchAdjustment & Record<string, unknown>>
            columns={columns}
            fetchData={fetchRows}
            refreshOn={visible}
          />
        )}
      </ITCard>

      <ITDialog isOpen={rejecting !== null} onClose={() => setRejecting(null)} className="max-w-lg">
        <DialogHeader icon={<LuX size={20} />} title="Rechazar corrección" subtitle={rejecting ? `${rejecting.requestedByName ?? "—"} · ${whatOf(rejecting)}` : undefined} />
        <ITTextarea name="decisionNote" label="Motivo del rechazo (lo ve la persona)" value={note} onChange={(value) => setNote(value)} rows={3} />
        <div className="mt-4 flex justify-end gap-2">
          <ITButton variant="outlined" color="secondary" onClick={() => setRejecting(null)}>Cancelar</ITButton>
          <ITButton variant="filled" color="danger" disabled={busy !== null || note.trim().length < 5} onClick={() => rejecting && void decide(rejecting, false)}>
            Rechazar
          </ITButton>
        </div>
      </ITDialog>

      <ITDialog isOpen={history !== null} onClose={() => setHistory(null)} className="max-w-2xl">
        <DialogHeader
          icon={<LuHistory size={20} />}
          title="Historial de la checada"
          subtitle={history && history !== "loading" ? `${history.punch.name} · ${history.punch.employeeNumber || "sin número"}` : undefined}
        />
        {history === "loading" && <ContentSkeleton />}
        {history && history !== "loading" && (
          <div className="flex flex-col gap-3">
            <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
              <div className="rounded-xl bg-slate-50 p-3">
                <ITText muted className="block !text-[11px] font-semibold uppercase tracking-[0.06em]">Original (no se modifica)</ITText>
                <ITText className="block !text-[14px] font-bold">{when(history.punch.occurredAt)}</ITText>
              </div>
              <div className="rounded-xl bg-emerald-50 p-3">
                <ITText muted className="block !text-[11px] font-semibold uppercase tracking-[0.06em]">Vigente para la jornada</ITText>
                <ITText className="block !text-[14px] font-bold">{when(history.effective.occurredAt)}</ITText>
              </div>
            </div>
            <ITText className="!text-[13px] font-semibold">Bitácora</ITText>
            {history.audit.length === 0 ? (
              <ITText muted className="!text-[12px]">Sin movimientos registrados.</ITText>
            ) : (
              <ol className="flex max-h-[280px] flex-col gap-1.5 overflow-y-auto">
                {history.audit.map((entry) => (
                  <li key={entry.id} className="flex items-center justify-between gap-3 rounded-lg border border-slate-100 px-3 py-2 text-[12px]">
                    <span className="min-w-0 truncate">
                      <span className="font-semibold text-slate-800">{AUDIT_LABEL[entry.action] ?? entry.action}</span>
                      <span className="text-slate-500"> · {entry.userName ?? "sistema"}</span>
                    </span>
                    <span className="shrink-0 tabular-nums text-slate-500">{when(entry.createdAt)}</span>
                  </li>
                ))}
              </ol>
            )}
          </div>
        )}
        <div className="mt-4 flex justify-end">
          <ITButton variant="outlined" color="secondary" onClick={() => setHistory(null)}>Cerrar</ITButton>
        </div>
      </ITDialog>
    </>
  );
};
