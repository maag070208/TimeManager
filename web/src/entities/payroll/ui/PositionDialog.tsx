import { useEffect, useState } from "react";
import { ITAlert, ITButton, ITDialog, ITInput } from "@axzydev/axzy_ui_system";
import { LuWallet } from "react-icons/lu";
import { useTranslation } from "react-i18next";
import { DialogHeader } from "@shared/ui/dialog-header";
import { errorMessage } from "@shared/api/errors";
import { payrollApi } from "../api/payrollApi";
import type { PayrollPosition } from "../model/types";

const amountOf = (raw: string): number | null | undefined => {
  if (!raw.trim()) return null;
  const value = Number(raw);
  return value > 0 ? value : undefined;
};
const text = (value: number | null | undefined): string => (value != null ? String(value) : "");

interface Props {
  /** Puesto a editar, `"new"` para dar de alta o `null` con el diálogo cerrado. */
  position: PayrollPosition | "new" | null;
  onClose: () => void;
  /** Tras guardar, con el aviso para mostrar. */
  onSaved: (message: string) => void;
}

/** El único formulario de puesto: lo usan Catálogos y Nómina configurable. */
export default function PositionDialog({ position, onClose, onSaved }: Props) {
  const { t } = useTranslation("payroll", { keyPrefix: "positions" });
  const [form, setForm] = useState({ name: "", dailySalary: "", sbcDaily: "" });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (position === null) return;
    setError(null);
    setForm(position === "new"
      ? { name: "", dailySalary: "", sbcDaily: "" }
      : { name: position.name, dailySalary: text(position.dailySalary), sbcDaily: text(position.sbcDaily) });
  }, [position]);

  const dailySalary = amountOf(form.dailySalary);
  const sbcDaily = amountOf(form.sbcDaily);
  const valid = form.name.trim().length >= 2 && dailySalary !== undefined && sbcDaily !== undefined;

  const save = async () => {
    if (!valid || position === null) return;
    setSaving(true);
    try {
      const body = { name: form.name.trim(), dailySalary, sbcDaily };
      if (position === "new") await payrollApi.createPosition(body);
      else await payrollApi.updatePosition(position.id, body);
      onSaved(position === "new" ? t("toast.created") : t("toast.updated"));
    } catch (cause) {
      setError(errorMessage(cause, t("errors.save")));
    } finally {
      setSaving(false);
    }
  };

  return (
    <ITDialog isOpen={position !== null} onClose={onClose} className="max-w-xl">
      <DialogHeader icon={<LuWallet size={20} />} title={position === "new" ? t("dialog.new") : t("dialog.edit")} subtitle={t("dialog.subtitle")} />
      <div className="flex flex-col gap-3">
        {error && <ITAlert variant="error" dismissible onDismiss={() => setError(null)}>{error}</ITAlert>}
        <ITInput name="payrollProfileName" label={t("dialog.name")} value={form.name} onChange={(event) => setForm((prev) => ({ ...prev, name: event.target.value }))} placeholder={t("dialog.namePlaceholder")} />
        <ITInput name="payrollProfileSalary" label={t("dialog.salary")} type="number" value={form.dailySalary} onChange={(event) => setForm((prev) => ({ ...prev, dailySalary: String(event.target.value ?? "") }))} />
        <ITInput name="payrollProfileSbc" label={t("dialog.sbc")} type="number" value={form.sbcDaily} onChange={(event) => setForm((prev) => ({ ...prev, sbcDaily: String(event.target.value ?? "") }))} />
        <div className="flex justify-end gap-2 pt-2">
          <ITButton variant="outlined" color="secondary" size="sm" className="tm-row-button" onClick={onClose}>{t("dialog.cancel")}</ITButton>
          <ITButton variant="filled" color="primary" size="sm" className="tm-row-button" disabled={saving || !valid} onClick={() => void save()}>{t("dialog.save")}</ITButton>
        </div>
      </div>
    </ITDialog>
  );
}
