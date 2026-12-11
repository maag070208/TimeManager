import { ITSearchSelect } from "@shared/ui/it-search-select";
import { useState } from "react";
import {
  FileTypeEnum,
  ITButton,
  ITDialog,
  ITDropfile,
  ITFlex,
  ITGrid,
  ITInput,
  ITText,
} from "@axzydev/axzy_ui_system";
import { LuCircleCheck, LuCircleHelp, LuLock, LuRefreshCw } from "react-icons/lu";
import { useTranslation } from "react-i18next";
import type { Department } from "@entities/department";
import { roleLabel } from "@entities/user";
import { JobTitleSelect } from "@entities/payroll";
import DepartmentSelect from "./DepartmentSelect";
import { DialogHeader } from "@shared/ui/dialog-header";
import type { UserFormValues } from "../model/useUserForm";
import type { UniqueState, UniqueField } from "../model/useUserForm";

/** Aviso debajo de un dato único: "Disponible" cuando está libre. Mientras verifica, Tic flota abajo a la derecha. */
function UniqueHint({ state }: { state?: UniqueState }) {
  const { t: tt } = useTranslation("users");
  if (state === "available") {
    return (
      <ITText as="span" className="mt-1 flex items-center gap-1 text-[12px]" style={{ color: "var(--color-success)" }}>
        <LuCircleCheck size={13} />
        {tt("form.available")}
      </ITText>
    );
  }
  return null;
}

/**
 * Campos de un paso del formulario de usuario. No dibujan tarjeta ni título:
 * la página los envuelve en `FormSection` y el diálogo en un bloque simple.
 */
interface Props {
  step: "personal" | "access" | "org" | "docs";
  uniqueness?: Record<UniqueField, UniqueState>;
  isEdit: boolean;
  /**
   * ¿Se editan aquí los datos de la persona (nombre, apellidos, correo, nº de
   * empleado y puesto)? `false` cuando la cuenta tiene expediente: esos campos
   * viven en `/employees/:id/edit` y este paso no se muestra.
   */
  personFields?: boolean;
  form: UserFormValues;
  errors?: Record<string, string>;
  onFieldChange: (field: keyof UserFormValues, value: string) => void;
  onBlur?: (field: keyof UserFormValues) => void;
  onDepartmentChange: (value: string) => void;
  /** Alta del departamento desde el formulario (solo con `departments.manage`). */
  onCreateDepartment?: (name: string) => Promise<void>;
  departments: Department[];
  selectedDept: Department | undefined;
  roleGuidance: { title: string; summary: string; actions: string[] };
  roleOptions: Array<Record<string, string>>;
  // Documentación del alta (opcional)
  requiredDocs?: Array<{ key: string; label: string; typeId: string | null }>;
  onPickDoc?: (key: string, file: File) => void;
  /** Alta: genera otra contraseña provisional. */
  onRegeneratePassword?: () => void;
  /** Alta: horario que se asigna desde hoy (vacío = sin horario). */
  schedule?: { options: Array<{ value: string; label: string }>; value: string; onChange: (value: string) => void };
}

export default function UserFormFields({
  step,
  uniqueness,
  isEdit,
  personFields = true,
  form,
  errors,
  onFieldChange,
  onBlur,
  onDepartmentChange,
  onCreateDepartment,
  departments,
  selectedDept,
  roleGuidance,
  roleOptions,
  requiredDocs,
  onPickDoc,
  onRegeneratePassword,
  schedule,
}: Props) {
  const { t: tt } = useTranslation(["users", "common"]);
  const fieldError = (key: string) => errors?.[key];
  const blob = (field: keyof UserFormValues) => () => onBlur?.(field);
  const [helpOpen, setHelpOpen] = useState(false);

  return (
    <>
      {step === "personal" && personFields && (
        <>
          <ITGrid container columns={12} spacing={4}>
            <ITGrid item xs={12} md={4}>
              <ITInput name="u_name" label={tt("form.name")} value={form.name} onChange={(e) => onFieldChange("name", e.target.value)} onBlur={blob("name")} required error={fieldError("name")} />
            </ITGrid>
            <ITGrid item xs={12} md={4}>
              <ITInput name="u_second" label={tt("form.secondName")} value={form.middleName} onChange={(e) => onFieldChange("middleName", e.target.value)} />
            </ITGrid>
            <ITGrid item xs={12} md={4}>
              <ITInput name="u_apa" label={tt("form.paternalSurname")} value={form.paternalSurname} onChange={(e) => onFieldChange("paternalSurname", e.target.value)} onBlur={blob("paternalSurname")} required={!isEdit} error={fieldError("paternalSurname")} />
            </ITGrid>
            <ITGrid item xs={12} md={4}>
              <ITInput name="u_ama" label={tt("form.maternalSurname")} value={form.maternalSurname} onChange={(e) => onFieldChange("maternalSurname", e.target.value)} />
            </ITGrid>
            <ITGrid item xs={12} md={4}>
              <ITInput name="u_email" type="email" label={tt("form.email")} value={form.email} onChange={(e) => onFieldChange("email", e.target.value)} onBlur={blob("email")} placeholder={tt("form.emailPlaceholder")} error={fieldError("email")} />
              <UniqueHint state={uniqueness?.email} />
            </ITGrid>
            <ITGrid item xs={12} md={4}>
              <ITInput name="u_num" label={tt("form.employeeNo")} value={form.employeeNumber} onChange={(e) => onFieldChange("employeeNumber", e.target.value)} onBlur={blob("employeeNumber")} required={!isEdit} error={fieldError("employeeNumber")} />
              <UniqueHint state={uniqueness?.employeeNumber} />
            </ITGrid>
            <ITGrid item xs={12} md={4}>
              <JobTitleSelect name="u_jobTitle" label={tt("form.position")} value={form.jobTitle} onChange={(value) => onFieldChange("jobTitle", value)} error={fieldError("jobTitle")} />
            </ITGrid>
          </ITGrid>
        </>
      )}

      {step === "access" && (
        <>
          <ITGrid container columns={12} spacing={4}>
            <ITGrid item xs={12} md={6}>
              <ITInput name="u_username" label={tt("form.username")} value={form.username} onChange={(e) => onFieldChange("username", e.target.value)} onBlur={blob("username")} required error={fieldError("username")} />
              <UniqueHint state={uniqueness?.username} />
            </ITGrid>
            <ITGrid item xs={12} md={6}>
              <ITFlex align="end" gap={2}>
                <ITFlex className="flex-1">
                  <ITSearchSelect name="u_role" label={tt("form.role")} options={roleOptions as never} value={form.role} onChange={(e) => onFieldChange("role", e.target.value as any)} required />
                </ITFlex>
                <ITButton variant="outlined" className="tm-icon-button" size="sm" color="gray" onClick={() => setHelpOpen(true)} ariaLabel={tt("form.roleGuide")} title={tt("form.roleGuide")}>
                  <LuCircleHelp size={14} />
                </ITButton>
              </ITFlex>
            </ITGrid>
            <ITGrid item xs={12}>
              <ITInput
                name="u_password"
                type={isEdit ? "password" : "text"}
                label={tt(isEdit ? "form.password" : "form.passwordTemporary")}
                value={form.password}
                onChange={(e) => onFieldChange("password", e.target.value)}
                onBlur={blob("password")}
                required={!isEdit}
                placeholder={isEdit ? tt("form.passwordPlaceholder") : ""}
                error={fieldError("password")}
                className={isEdit ? undefined : "font-mono"}
              />
              {!isEdit && (
                <ITFlex align="center" justify="between" gap={2} wrap="wrap" className="mt-1">
                  <ITText className="text-[12px] text-slate-500">{tt("form.passwordNewHint")}</ITText>
                  {onRegeneratePassword && (
                    <button type="button" className="inline-flex items-center gap-1 text-[12px] font-semibold text-slate-700 underline underline-offset-2" onClick={onRegeneratePassword}>
                      <LuRefreshCw size={11} /> {tt("form.passwordRegenerate")}
                    </button>
                  )}
                </ITFlex>
              )}
              {isEdit && (
                <ITFlex align="center" gap={2} className="mt-1">
                  <LuLock size={11} className="text-slate-400" />
                  <ITText className="text-[12px] text-slate-500">{tt("form.passwordEditHint")}</ITText>
                </ITFlex>
              )}
            </ITGrid>
          </ITGrid>
        </>
      )}

      {step === "org" && (
        <>
          <ITGrid container columns={12} spacing={4}>
            <ITGrid item xs={12} md={6}>
              <DepartmentSelect label={tt("form.department")} value={form.departmentId} departments={departments} onChange={onDepartmentChange} onCreate={onCreateDepartment} />
            </ITGrid>
            <ITGrid item xs={12} md={6}>
              <ITSearchSelect name="u_sub" label={tt("form.subarea")} options={(selectedDept?.subareas ?? []).map((s) => ({ value: s.id, label: s.name }))} value={form.subareaId} onChange={(event) => onFieldChange("subareaId", event.target.value)} />
            </ITGrid>
            {schedule && (
              <ITGrid item xs={12} md={6}>
                <ITSearchSelect
                  name="u_schedule"
                  label={tt("form.schedule")}
                  options={[{ value: "", label: tt("form.scheduleNone") }, ...schedule.options]}
                  value={schedule.value}
                  onChange={(event) => schedule.onChange(event.target.value)}
                />
                <ITText className={`mt-1 block !text-[11.5px] ${schedule.value ? "!text-slate-500" : "font-semibold !text-amber-700"}`}>
                  {tt(schedule.value ? "form.scheduleHint" : "form.scheduleMissingHint")}
                </ITText>
              </ITGrid>
            )}
          </ITGrid>
        </>
      )}

      {step === "docs" && (
        <>
          <ITGrid container columns={12} spacing={4}>
            {(requiredDocs ?? []).map((doc) => (
              <ITGrid item xs={12} md={6} key={doc.key}>
                <ITFlex direction="column" gap={1}>
                  <ITText className="text-[13px] font-semibold text-slate-600">{doc.label}</ITText>
                  <ITDropfile
                    autoUpload
                    onFileSelect={() => undefined}
                    onSubmit={(file) => onPickDoc?.(doc.key, file)}
                    acceptedFileTypes={[
                      FileTypeEnum.PNG,
                      FileTypeEnum.JPG,
                      FileTypeEnum.JPEG,
                      FileTypeEnum.PDF,
                    ]}
                    showStatusBadge
                  />
                </ITFlex>
              </ITGrid>
            ))}
          </ITGrid>
        </>
      )}

      <ITDialog isOpen={helpOpen} onClose={() => setHelpOpen(false)} className="max-w-md">
        <DialogHeader icon={<LuCircleHelp size={20} />} title={tt("form.roleGuide")} subtitle={roleLabel(form.role)} tone="info" />
        <div className="space-y-3">
          <ITText className="m-0 text-[14px] font-bold text-slate-800">{roleGuidance.title}</ITText>
          <ITText className="m-0 text-[13px] leading-5 text-slate-600">{roleGuidance.summary}</ITText>
          <ul className="m-0 list-none space-y-2 p-0 text-[13px] text-slate-600">
            {roleGuidance.actions.map((action) => (
              <li key={action} className="flex items-start gap-2">
                <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full" style={{ background: "var(--color-primary)" }} />
                {action}
              </li>
            ))}
          </ul>
          <ITText className="m-0 rounded-xl px-3 py-2 text-[12.5px] text-slate-500" style={{ background: "var(--color-secondary-100)" }}>
            {tt("form.roleVsPermissions")}
          </ITText>
        </div>
      </ITDialog>
    </>
  );
}

