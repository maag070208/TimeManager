import { ITButton, ITDialog, ITFlex, ITText, ITTextarea } from "@axzydev/axzy_ui_system";
import type { UseOvertimeApproval } from "../model/useOvertimeApproval";

/** Rechazo de días de tiempo extra con motivo opcional. */
export default function OvertimeRejectDialog({ fx }: { fx: UseOvertimeApproval }) {
  const { t } = fx;
  return (
    <ITDialog isOpen={!!fx.rejectDraft} onClose={fx.cancelReject} title={t("dialog.rejectTitle")}>
      <ITFlex direction="column" gap={4}>
        <ITText className="text-[12px] text-slate-600">
          {t("dialog.rejectMessage", { count: fx.rejectDraft?.items.length ?? 0 })}
        </ITText>
        <ITTextarea
          name="overtimeRejectNote"
          label={t("dialog.noteLabel")}
          placeholder={t("dialog.notePlaceholder")}
          rows={3}
          value={fx.rejectDraft?.note ?? ""}
          onChange={fx.setRejectNote}
        />
        <ITFlex justify="end" gap={2}>
          <ITButton variant="outlined" color="gray" onClick={fx.cancelReject} disabled={fx.saving}>
            {t("cancel")}
          </ITButton>
          <ITButton variant="filled" color="danger" onClick={() => void fx.confirmReject()} disabled={fx.saving}>
            {t("actions.reject")}
          </ITButton>
        </ITFlex>
      </ITFlex>
    </ITDialog>
  );
}
