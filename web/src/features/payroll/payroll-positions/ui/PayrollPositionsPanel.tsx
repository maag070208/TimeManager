import { useCallback, useEffect, useState } from "react";
import { DataTable } from "@shared/ui/data-table";
import { ITAlert, ITBadget, ITButton, ITConfirmDialog, ITText, ITToast, type Column, type ITDataTableFetchParams, type ITDataTableResponse } from "@axzydev/axzy_ui_system";
import { LuPencil, LuPlus, LuPower, LuPowerOff, LuUserCheck } from "react-icons/lu";
import { PositionDialog, payrollApi, type PayrollPosition } from "@entities/payroll";
import { BentoFilterCards } from "@shared/ui/bento-filter-cards";
import { HelpTip } from "@shared/ui/help-tip";
import { useNavigate } from "react-router-dom";
import { useTranslation } from "react-i18next";
import { RowAction } from "@shared/ui/row-action";
import { errorMessage } from "@shared/api/errors";

type Filter = "all" | "active" | "inactive";
const money = (value: number) => value.toLocaleString("es-MX", { style: "currency", currency: "MXN" });

export default function PayrollPositionsPanel() {
  const navigate = useNavigate();
  const { t } = useTranslation("payroll", { keyPrefix: "positions" });
  const [positions, setPositions] = useState<PayrollPosition[]>([]);
  const [filter, setFilter] = useState<Filter>("all");
  const [error, setError] = useState<string | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [editing, setEditing] = useState<PayrollPosition | "new" | null>(null);
  const [statusTarget, setStatusTarget] = useState<PayrollPosition | null>(null);
  const [reloadToken, setReloadToken] = useState(0);

  const load = useCallback(async () => {
    try {
      setPositions(await payrollApi.positions());
    } catch (cause) {
      setError(errorMessage(cause, t("errors.load")));
    }
  }, [t]);

  useEffect(() => { void load(); }, [load]);

  const onSaved = async (message: string) => {
    setToast(message);
    setEditing(null);
    await load();
    setReloadToken((value) => value + 1);
  };
  const confirmToggleActive = async () => {
    if (!statusTarget) return;
    setSaving(true);
    try {
      await payrollApi.updatePosition(statusTarget.id, { active: !statusTarget.active });
      setToast(statusTarget.active ? t("toast.deactivated") : t("toast.activated"));
      setStatusTarget(null);
      await load();
      setReloadToken((value) => value + 1);
    } catch (cause) { setError(errorMessage(cause, t("errors.update"))); }
    finally { setSaving(false); }
  };
  const visible = positions.filter((position) => filter === "all" || (filter === "active" ? position.active : !position.active));
  const assigned = positions.reduce((sum, position) => sum + position.employees.length, 0);
  const columns: Column<PayrollPosition>[] = [
    { key: "name", label: t("cols.name"), type: "string", sortable: true, render: (row) => <ITText className="block font-semibold">{row.name}</ITText> },
    { key: "dailySalary", label: t("cols.salary"), type: "number", render: (row) => row.dailySalary != null ? <span className="tabular-nums">{money(row.dailySalary)}</span> : <span className="text-slate-400">{t("noSalary")}</span> },
    { key: "sbcDaily", label: t("cols.sbc"), type: "number", render: (row) => <span className="tabular-nums">{row.sbcDaily != null ? money(row.sbcDaily) : "—"}</span> },
    { key: "employees", label: t("cols.staff"), type: "number", render: (row) => <ITBadget color={row.employees.length ? "success" : "gray"} size="sm">{t("assignedCount", { count: row.employees.length })}</ITBadget> },
    { key: "active", label: t("cols.status"), type: "string", render: (row) => <ITBadget color={row.active ? "success" : "warning"} size="sm">{row.active ? t("active") : t("inactive")}</ITBadget> },
    { key: "actions", label: "", type: "actions", actions: (row) => (
      <div className="flex justify-end gap-1.5">
        <RowAction icon={<LuPencil size={14} />} label={t("actions.edit")} onClick={() => setEditing(row)} />
        <RowAction icon={<LuUserCheck size={14} />} label={t("actions.assign")} tone="success" disabled={!row.active} onClick={() => navigate(`/payroll/assign?position=${row.id}`)} />
        <RowAction icon={row.active ? <LuPowerOff size={14} /> : <LuPower size={14} />} label={row.active ? t("actions.deactivate") : t("actions.activate")} tone={row.active ? "warning" : "success"} onClick={() => setStatusTarget(row)} />
      </div>
    ) },
  ];
  const fetchData = async (params: ITDataTableFetchParams): Promise<ITDataTableResponse<PayrollPosition>> => {
    const start = (params.page - 1) * params.limit;
    return { data: visible.slice(start, start + params.limit), total: visible.length };
  };

  return (
    <div className="flex flex-col gap-4">
      {error && <ITAlert variant="error" dismissible onDismiss={() => setError(null)}>{error}</ITAlert>}
      <div className="flex flex-wrap items-center justify-end gap-2">
        <HelpTip text={t("help")} />
        <ITButton variant="outlined" color="secondary" size="sm" className="tm-row-button" onClick={() => navigate("/settings/catalogs?tab=positions")}>{t("catalog")}</ITButton>
        <ITButton variant="filled" color="primary" size="sm" className="tm-row-button" onClick={() => setEditing("new")}><LuPlus size={14} className="mr-1" /> {t("new")}</ITButton>
      </div>
      <BentoFilterCards items={[{ id: "all", label: t("cards.all"), value: positions.length, caption: t("cards.allCaption", { count: assigned }) }, { id: "active", label: t("cards.active"), value: positions.filter((position) => position.active).length, caption: t("cards.activeCaption") }, { id: "inactive", label: t("cards.inactive"), value: positions.filter((position) => !position.active).length, caption: t("cards.inactiveCaption") }]} activeId={filter} onSelect={(id) => setFilter(id as Filter)} />
      <DataTable key={`${filter}-${reloadToken}`} showViewToggle={false} defaultItemsPerPage={50} itemsPerPageOptions={[25, 50, 100]} layout="fixed" density="compact" virtualized virtualizedMaxHeight={400} rowHeight={50} columns={columns as unknown as Column<Record<string, unknown>>[]} fetchData={fetchData as never} variant="minimal" onRowClick={(row) => setEditing(row as unknown as PayrollPosition)} />
      <PositionDialog position={editing} onClose={() => setEditing(null)} onSaved={(message) => void onSaved(message)} />
      <ITConfirmDialog
        isOpen={!!statusTarget}
        onClose={() => setStatusTarget(null)}
        onConfirm={() => void confirmToggleActive()}
        title={statusTarget?.active ? t("confirm.deactivateTitle") : t("confirm.activateTitle")}
        message={statusTarget?.active
          ? t("confirm.deactivateMessage", { name: statusTarget.name })
          : t("confirm.activateMessage", { name: statusTarget?.name ?? "" })}
        confirmLabel={statusTarget?.active ? t("confirm.deactivate") : t("confirm.activate")}
        cancelLabel={t("confirm.cancel")}
        variant={statusTarget?.active ? "warning" : "success"}
        loading={saving}
      />
      {toast && <ITToast message={toast} type="success" position="bottom-center" duration={2500} onClose={() => setToast(null)} />}
    </div>
  );
}
