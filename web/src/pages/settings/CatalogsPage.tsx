import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { DataTable } from "@shared/ui/data-table";
import { newId } from "@shared/lib/newId";
import { useSearchParams } from "react-router-dom";
import { useTranslation } from "react-i18next";
import { ITAlert, ITBadget, ITButton, ITCard, ITConfirmDialog, ITDialog, ITFlex, ITInput, ITSearchSelect, ITText, ITToast, type Column, type ITDataTableFetchParams, type ITDataTableResponse } from "@axzydev/axzy_ui_system";
import { ITPage } from "@shared/ui/page";
import { TabBar } from "@shared/ui/tab-bar";
import { BentoKpiGrid } from "@shared/ui/bento-filter-cards";
import { RowAction } from "@shared/ui/row-action";
import { DialogHeader } from "@shared/ui/dialog-header";
import { HelpTip } from "@shared/ui/help-tip";
import { LuBookOpen, LuBriefcase, LuBuilding2, LuFileText, LuPencil, LuPlus, LuTrash2 } from "react-icons/lu";
import { nomApi, type LeaveType } from "@entities/nom";
import { personalApi, type DocumentType } from "@entities/hr";
import { departmentsApi, type Department } from "@entities/department";
import { payrollApi, type PayrollPosition } from "@entities/payroll";
import { errorMessage } from "@shared/api/errors";

type CatalogKey = "leave" | "documents" | "departments" | "positions";

/** Salario opcional: vacío = sin salario; `undefined` = valor inválido. */
const salaryOf = (raw: string): number | null | undefined => {
  if (!raw.trim()) return null;
  const value = Number(raw);
  return value > 0 ? value : undefined;
};

interface EditTarget { catalog: CatalogKey; row?: LeaveType | DocumentType | Department | PayrollPosition }
type CatalogRow = LeaveType & DocumentType & Department & PayrollPosition;

/** Catálogos maestros del cliente, con alta, edición y baja lógica. */
export default function CatalogsPage() {
  const { t } = useTranslation("catalog", { keyPrefix: "client" });
  const [searchParams, setSearchParams] = useSearchParams();
  const initialTab = searchParams.get("tab");
  const [tab, setTabState] = useState<CatalogKey>(
    initialTab === "documents" || initialTab === "departments" || initialTab === "positions" ? initialTab : "leave"
  );
  const setTab = (value: CatalogKey) => {
    setTabState(value);
    setSearchParams({ tab: value }, { replace: true });
  };
  const tableRef = useRef<HTMLDivElement>(null);
  const [leaveTypes, setLeaveTypes] = useState<LeaveType[]>([]);
  const [documentTypes, setDocumentTypes] = useState<DocumentType[]>([]);
  const [departments, setDepartments] = useState<Department[]>([]);
  const [positions, setPositions] = useState<PayrollPosition[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [editing, setEditing] = useState<EditTarget | null>(null);
  const [removing, setRemoving] = useState<EditTarget | null>(null);
  const [form, setForm] = useState({ name: "", key: "", paid: "false", required: "false", dailySalary: "" });

  const load = useCallback(async () => {
    try {
      const [nextLeave, nextDocs, nextDepts, nextPositions] = await Promise.all([
        nomApi.leaveTypes(true),
        personalApi.documentTypes(true),
        departmentsApi.list(true),
        payrollApi.positions(),
      ]);
      setLeaveTypes(nextLeave);
      setDocumentTypes(nextDocs);
      setDepartments(nextDepts);
      setPositions(nextPositions);
    } catch (cause) {
      setError(errorMessage(cause, t("errors.load")));
    }
  }, [t]);

  useEffect(() => { void load(); }, [load]);

  const openCreate = () => {
    setForm({ name: "", key: "", paid: "false", required: "false", dailySalary: "" });
    setEditing({ catalog: tab });
  };

  const openEdit = (catalog: CatalogKey, row: EditTarget["row"]) => {
    if (!row) return;
    const extra = "paid" in row ? { paid: String(row.paid) } : "required" in row ? { required: String(row.required) } : "dailySalary" in row ? { dailySalary: row.dailySalary != null ? String(row.dailySalary) : "" } : {};
    setForm({ name: row.name, key: "key" in row ? row.key : "", paid: "false", required: "false", dailySalary: "", ...extra });
    setEditing({ catalog, row });
  };

  const save = async () => {
    if (!editing || form.name.trim().length < 3) return;
    setSaving(true);
    setError(null);
    try {
      const id = editing.row?.id;
      if (editing.catalog === "leave" && "key" in (editing.row ?? {})) {
        await nomApi.updateType(id!, { name: form.name.trim(), paid: form.paid === "true" });
        setToast(t("toast.leaveUpdated"));
      } else if (editing.catalog === "leave") {
        await nomApi.createType({ key: form.key || form.name, name: form.name.trim(), paid: form.paid === "true" });
        setToast(t("toast.leaveAdded"));
      } else if (editing.catalog === "documents" && "required" in (editing.row ?? {})) {
        await personalApi.updateDocumentType(id!, { name: form.name.trim(), required: form.required === "true" });
        setToast(t("toast.documentUpdated"));
      } else if (editing.catalog === "documents") {
        await personalApi.createDocumentType(form.name.trim());
        setToast(t("toast.documentAdded"));
      } else if (editing.catalog === "departments" && id) {
        await departmentsApi.update(id, { name: form.name.trim() });
        setToast(t("toast.departmentUpdated"));
      } else if (editing.catalog === "departments") {
        await departmentsApi.create({ name: form.name.trim() });
        setToast(t("toast.departmentAdded"));
      } else if (editing.catalog === "positions" && id) {
        await payrollApi.updatePosition(id, { name: form.name.trim(), dailySalary: salaryOf(form.dailySalary) });
        setToast(t("toast.positionUpdated"));
      } else if (editing.catalog === "positions") {
        await payrollApi.createPosition({ name: form.name.trim(), dailySalary: salaryOf(form.dailySalary) });
        setToast(t("toast.positionAdded"));
      }
      setEditing(null);
      await load();
    } catch (cause) {
      setError(errorMessage(cause, t("errors.save")));
    } finally {
      setSaving(false);
    }
  };

  const remove = async () => {
    if (!removing?.row) return;
    setSaving(true);
    try {
      const id = removing.row.id;
      if (removing.catalog === "leave") await nomApi.removeType(id);
      else if (removing.catalog === "documents") await personalApi.removeDocumentType(id);
      else if (removing.catalog === "departments") await departmentsApi.remove(id);
      else await payrollApi.updatePosition(id, { active: false });
      setToast(t("toast.removed"));
      setRemoving(null);
      await load();
    } catch (cause) {
      setError(errorMessage(cause, t("errors.remove")));
    } finally {
      setSaving(false);
    }
  };

  const actionsColumn = (catalog: CatalogKey): Column<CatalogRow> => ({
    key: "actions",
    label: t("cols.actions"),
    type: "actions",
    width: 110,
    cellClassName: "whitespace-nowrap",
    actions: (row) => (
      <div className="flex gap-1.5">
        <RowAction icon={<LuPencil size={14} />} label={t("actions.edit")} onClick={() => openEdit(catalog, row as unknown as EditTarget["row"])} />
        <RowAction icon={<LuTrash2 size={14} />} label={t("actions.remove")} tone="danger" onClick={() => setRemoving({ catalog, row: row as unknown as EditTarget["row"] })} />
      </div>
    ),
  });

  const leaveRows = useMemo(() => leaveTypes, [leaveTypes]);
  const docRows = useMemo(() => documentTypes, [documentTypes]);
  const deptRows = useMemo(() => departments, [departments]);
  const positionRows = useMemo(() => positions, [positions]);
  const activeRows = tab === "leave" ? leaveRows : tab === "documents" ? docRows : tab === "departments" ? deptRows : positionRows;

  // Cambia con cada recarga del catálogo activo (alta, edición o baja).
  const tableKey = useMemo(() => `${tab}-${newId()}`, [tab, activeRows]);

  const leaveColumns: Column<CatalogRow>[] = [
    { key: "name", label: t("cols.name"), type: "string", render: (row) => <ITText className="font-semibold !text-[12px]">{row.name}</ITText> },
    { key: "key", label: t("cols.key"), type: "string", width: 220, render: (row) => <span className="font-mono text-[11.5px] text-slate-500">{row.key}</span> },
    { key: "paid", label: t("cols.paid"), type: "string", width: 160, render: (row) => <ITBadget color={row.paid ? "success" : "gray"} size="sm">{row.paid ? t("values.paid") : t("values.unpaid")}</ITBadget> },
    { key: "active", label: t("cols.status"), type: "string", width: 120, render: (row) => <ITBadget color={row.active ? "success" : "gray"} size="sm">{row.active ? t("values.active") : t("values.inactive")}</ITBadget> },
    actionsColumn("leave"),
  ];
  const docColumns: Column<CatalogRow>[] = [
    { key: "name", label: t("cols.name"), type: "string", render: (row) => <ITText className="font-semibold !text-[12px]">{row.name}</ITText> },
    { key: "required", label: t("cols.required"), type: "string", width: 180, render: (row) => <ITBadget color={row.required ? "warning" : "gray"} size="sm">{row.required ? t("values.required") : t("values.optional")}</ITBadget> },
    { key: "active", label: t("cols.status"), type: "string", width: 120, render: (row) => <ITBadget color={row.active ? "success" : "gray"} size="sm">{row.active ? t("values.active") : t("values.inactive")}</ITBadget> },
    actionsColumn("documents"),
  ];
  const deptColumns: Column<CatalogRow>[] = [
    { key: "name", label: t("cols.name"), type: "string", render: (row) => <ITText className="font-semibold !text-[12px]">{row.name}</ITText> },
    { key: "people", label: t("cols.people"), type: "number", width: 140, render: (row) => <span className="tabular-nums text-[12px]">{row._count?.users ?? 0}</span> },
    { key: "active", label: t("cols.status"), type: "string", width: 120, render: (row) => <ITBadget color={row.active ? "success" : "gray"} size="sm">{row.active ? t("values.active") : t("values.inactive")}</ITBadget> },
    actionsColumn("departments"),
  ];
  const positionColumns: Column<CatalogRow>[] = [
    { key: "name", label: t("cols.position"), type: "string", render: (row) => <ITText className="font-semibold !text-[12px]">{row.name}</ITText> },
    { key: "salary", label: t("cols.salary"), type: "number", width: 160, render: (row) => row.dailySalary != null ? <span className="tabular-nums text-[12px]">${row.dailySalary.toFixed(2)}</span> : <span className="text-[12px] text-slate-400">{t("values.noSalary")}</span> },
    { key: "people", label: t("cols.people"), type: "number", width: 120, render: (row) => <span className="tabular-nums text-[12px]">{row.employees.length}</span> },
    { key: "active", label: t("cols.status"), type: "string", width: 120, render: (row) => <ITBadget color={row.active ? "success" : "gray"} size="sm">{row.active ? t("values.active") : t("values.inactive")}</ITBadget> },
    actionsColumn("positions"),
  ];

  const columns = tab === "leave" ? leaveColumns : tab === "documents" ? docColumns : tab === "departments" ? deptColumns : positionColumns;
  const fetchRows = async (params: ITDataTableFetchParams): Promise<ITDataTableResponse<Record<string, unknown>>> => {
    const start = (params.page - 1) * params.limit;
    return { data: (activeRows as unknown as Record<string, unknown>[]).slice(start, start + params.limit), total: activeRows.length };
  };

  return (
    <ITPage title={t("title")} description={t("description")} icon={<LuBookOpen size={20} />}
      actions={<ITButton variant="filled" color="primary" className="tm-row-button" onClick={openCreate}><LuPlus size={13} className="mr-1" /> {t("add")}</ITButton>}
    >
      <div className="flex flex-col gap-4 pb-12">
        {error && <ITAlert variant="error" dismissible onDismiss={() => setError(null)}>{error}</ITAlert>}
        <ITText muted className="!text-[12px]">
          {t("history")}
        </ITText>

        <BentoKpiGrid
          items={[
            { id: "leave", label: t("plural.leave"), value: leaveTypes.length, caption: t("captions.leave"), icon: <LuBookOpen size={14} />, tone: "info" },
            { id: "documents", label: t("plural.documents"), value: documentTypes.length, caption: t("captions.documents"), icon: <LuFileText size={14} />, tone: "neutral" },
            { id: "departments", label: t("plural.departments"), value: departments.length, caption: t("captions.departments"), icon: <LuBuilding2 size={14} />, tone: "success" },
            { id: "positions", label: t("plural.positions"), value: positions.length, caption: t("captions.positions"), icon: <LuBriefcase size={14} />, tone: "warning" },
          ]}
          activeId={tab}
          onSelect={(id) => {
            setTab(id as CatalogKey);
            tableRef.current?.scrollIntoView({ behavior: "smooth", block: "start" });
          }}
        />

        <div ref={tableRef} className="scroll-mt-4" />
        <TabBar items={[
          { id: "leave", label: t("tabs.leave", { count: leaveTypes.length }) },
          { id: "documents", label: t("tabs.documents", { count: documentTypes.length }) },
          { id: "departments", label: t("tabs.departments", { count: departments.length }) },
          { id: "positions", label: t("tabs.positions", { count: positions.length }) },
        ]} value={tab} onChange={(id) => setTab(id as CatalogKey)} />

        <ITCard className="tm-hero-card tm-hero-card--sky" contentClassName="!p-5">
          <ITFlex align="center" gap={2}>
            <ITText className="font-bold">{t(`plural.${tab}`)}</ITText>
            <HelpTip text={t(`help.${tab}`)} />
          </ITFlex>
          <div className="mt-3">
            <DataTable
              // La tabla pide sus filas al montarse: se remonta cuando llegan o cambian los datos.
              key={tableKey}
              columns={columns as unknown as Column<Record<string, unknown>>[]}
              fetchData={fetchRows as never}
              showViewToggle={false}
              defaultItemsPerPage={50}
              itemsPerPageOptions={[25, 50, 100]}
              layout="fixed"
              density="compact"
              virtualized
              virtualizedMaxHeight={400}
              rowHeight={50}
            />
          </div>
        </ITCard>
      </div>

      <ITDialog isOpen={!!editing} onClose={() => setEditing(null)} className="max-w-lg">
        <DialogHeader icon={<LuBookOpen size={20} />} title={editing ? t(editing.row ? "dialog.editTitle" : "dialog.addTitle", { what: t(`singular.${editing.catalog}`) }) : ""} subtitle={t("dialog.subtitle")} />
        <div className="flex flex-col gap-3">
          {editing?.catalog === "leave" && !editing.row && (
            <ITInput name="catalogKey" label={t("dialog.key")} placeholder={t("dialog.keyPlaceholder")} value={form.key} onChange={(event) => setForm((f) => ({ ...f, key: event.target.value.toUpperCase().replace(/[^A-Z0-9_]/g, "_") }))} />
          )}
          <ITInput name="catalogName" label={t("dialog.name")} value={form.name} onChange={(event) => setForm((f) => ({ ...f, name: event.target.value }))} />
          {editing?.catalog === "leave" && (
            <ITSearchSelect name="catalogPaid" label={t("dialog.paid")} value={form.paid} onChange={(value) => setForm((f) => ({ ...f, paid: String(value) }))} options={[{ value: "false", label: t("values.unpaid") }, { value: "true", label: t("values.paid") }]} />
          )}
          {editing?.catalog === "documents" && editing.row && (
            <ITSearchSelect name="catalogRequired" label={t("dialog.required")} value={form.required} onChange={(value) => setForm((f) => ({ ...f, required: String(value) }))} options={[{ value: "false", label: t("values.optional") }, { value: "true", label: t("values.required") }]} />
          )}
          {editing?.catalog === "positions" && (
            <ITInput name="catalogSalary" type="number" label={t("dialog.salary")} placeholder={t("dialog.salaryPlaceholder")} value={form.dailySalary} onChange={(event) => setForm((f) => ({ ...f, dailySalary: String(event.target.value ?? "") }))} />
          )}
        </div>
        <div className="mt-5 flex justify-end gap-2">
          <ITButton variant="outlined" color="secondary" className="tm-save-button" onClick={() => setEditing(null)} disabled={saving}>{t("actions.cancel")}</ITButton>
          <ITButton variant="filled" color="primary" className="tm-save-button" onClick={() => void save()} disabled={saving || form.name.trim().length < 3 || (editing?.catalog === "positions" && salaryOf(form.dailySalary) === undefined)}>{saving ? t("actions.saving") : t("actions.save")}</ITButton>
        </div>
      </ITDialog>

      <ITConfirmDialog
        isOpen={!!removing}
        onClose={() => setRemoving(null)}
        onConfirm={() => void remove()}
        title={t("remove.title")}
        message={t("remove.message")}
        confirmLabel={t("remove.confirm")}
        cancelLabel={t("actions.cancel")}
        variant="danger"
        loading={saving}
      />
      {toast && <ITToast message={toast} type="success" position="bottom-center" duration={2500} onClose={() => setToast(null)} />}
    </ITPage>
  );
}
