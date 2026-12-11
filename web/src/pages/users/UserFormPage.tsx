import { useState, type KeyboardEvent } from "react";
import { ITAlert, ITButton, ITStack } from "@axzydev/axzy_ui_system";
import { ITPage } from "@shared/ui/page";
import { LuBuilding2, LuFileUp, LuIdCard, LuShieldCheck, LuUserPlus } from "react-icons/lu";
import { useNavigate } from "react-router-dom";
import { useTranslation } from "react-i18next";
import {
  UserFormFields,
  useUserForm,
} from "@features/user/user-form";
import { CreatedAccessCard, type CreatedAccess } from "@shared/ui/access-card";
import { useGoBack } from "@shared/lib/useGoBack";
import { FormSection } from "@shared/ui/form-section";
import { LiveSummary, LiveSummaryRow } from "@shared/ui/live-summary";
import { StickyActions } from "@shared/ui/sticky-actions";

interface AppStep {
  label: string;
  description?: string;
  complete: boolean;
  content: React.ReactNode;
  icon?: React.ReactNode;
}

/** Clave de la guía de Tic para cada campo (por el `name` del input). */

/** «Dar de alta a otra persona» vuelve a montar el formulario limpio, con otra contraseña. */
export default function UserFormPage() {
  const [round, setRound] = useState(0);
  return <UserFormScreen key={round} onAnother={() => setRound((r) => r + 1)} />;
}

function UserFormScreen({ onAnother }: { onAnother: () => void }) {
  const [access, setAccess] = useState<CreatedAccess | null>(null);
  const navigate = useNavigate();
  const goBack = useGoBack();
  const { t: tt } = useTranslation(["users", "common", "employees"]);

  const userForm = useUserForm();
  const { isEdit } = userForm;

  // Campo del formulario (`name` del input) para cada dato con error.
  const INPUT_NAME: Partial<Record<keyof typeof userForm.form, string>> = {
    name: "u_name",
    username: "u_username",
    password: "u_password",
    email: "u_email",
    employeeNumber: "u_num",
    jobTitle: "u_jobTitle",
  };

  const handleFinish = () => {
    userForm.handleSubmit().then((result) => {
      if (result.ok) {
        if (result.access) setAccess(result.access);
        else goBack("/employees");
        return;
      }
      const input = result.field ? INPUT_NAME[result.field] : undefined;
      if (input) document.querySelector<HTMLInputElement>(`[name="${input}"]`)?.focus();
    });
  };

  const title = isEdit ? tt("form.titleEdit") : tt("form.titleNew");
  const description = isEdit
    ? tt("form.descriptionEdit")
    : tt("form.descriptionNew");
  const breadcrumb = isEdit ? tt("form.breadcrumbEdit") : tt("form.breadcrumbNew");

  if (access) {
    return (
      <ITPage className="m-0! p-0! px-8! min-w-full! pb-12!"
        noPadding
        title={title}
        description={description}
        backAction={() => goBack("/employees")}
        icon={<LuUserPlus size={20} />}
        breadcrumbs={[
          { label: tt("employees:breadcrumb"), onClick: () => navigate("/employees") },
          { label: breadcrumb },
        ]}
      >
        <CreatedAccessCard access={access} onDone={() => goBack("/employees")} onAnother={onAnother} />
      </ITPage>
    );
  }

  if (userForm.loading) {
    return (
      <ITPage className="m-0! p-0! px-8! min-w-full! pb-12!"
        noPadding
        title={title}
        description={description}
        loading
        backAction={() => goBack("/employees")}
        icon={<LuUserPlus size={20} />}
        breadcrumbs={[
          { label: tt("employees:breadcrumb"), onClick: () => navigate("/employees") },
          { label: breadcrumb },
        ]}
      >
        {null}
      </ITPage>
    );
  }

  const fieldsProps = {
    isEdit,
    personFields: true,
    form: userForm.form,
    errors: userForm.errors,
    onFieldChange: userForm.handleField,
    onBlur: userForm.handleBlur,
    onDepartmentChange: userForm.handleDepartmentChange,
    onCreateDepartment: userForm.createDepartment,
    departments: userForm.departments,
    selectedDept: userForm.selectedDept,
    roleGuidance: userForm.roleGuidance,
    roleOptions: userForm.ROLE_OPTIONS,
    onRegeneratePassword: userForm.regeneratePassword,
    requiredDocs: userForm.requiredDocs,
    onPickDoc: userForm.setDocFile,
    uniqueness: userForm.uniqueness,
    schedule: userForm.showSchedule
      ? {
          options: userForm.schedules.map((item) => ({ value: item.id, label: item.name })),
          value: userForm.scheduleId,
          onChange: userForm.setScheduleId,
        }
      : undefined,
  };

  // Enter pasa al siguiente campo del formulario, como en un formulario normal.
  const handleEnter = (event: KeyboardEvent<HTMLDivElement>) => {
    const target = event.target as HTMLElement;
    if (event.key !== "Enter" || target.tagName !== "INPUT" || target.getAttribute("role") === "combobox") return;
    const fields = Array.from(event.currentTarget.querySelectorAll<HTMLElement>("input, select, textarea")).filter(
      (el) => !(el as HTMLInputElement).disabled && (el as HTMLInputElement).type !== "hidden" && el.tabIndex !== -1
    );
    const next = fields[fields.indexOf(target) + 1];
    if (!next) return;
    event.preventDefault();
    next.focus();
  };

  const f = userForm.form;
  // Error del formulario: apaga la palomita de cada paso.
  const hasErrors = Object.keys(userForm.errors).length > 0;
  const steps: AppStep[] = [
    {
      label: tt("form.sectionPersonal"),
      description: tt("form.sectionPersonalHint"),
      icon: <LuIdCard size={15} />,
      complete: !!f.name.trim() && !!f.paternalSurname.trim() && !!f.employeeNumber.trim() && !hasErrors,
      content: <UserFormFields step="personal" {...fieldsProps} />,
    },
    {
      label: tt("form.sectionAccess"),
      description: tt("form.sectionAccessHint"),
      icon: <LuShieldCheck size={15} />,
      complete: !!f.username.trim() && (isEdit || !!f.password) && !!f.role && !hasErrors,
      content: <UserFormFields step="access" {...fieldsProps} />,
    },
    {
      label: tt("form.sectionOrganization"),
      description: tt("form.sectionOrganizationHint"),
      icon: <LuBuilding2 size={15} />,
      complete: !!f.departmentId,
      content: <UserFormFields step="org" {...fieldsProps} />,
    },
    ...(userForm.showDocs
      ? [
          {
            label: tt("form.stepDocs"),
            description: tt("form.docsHint", { docs: userForm.requiredDocs.map((d) => d.label).join(", ") }),
            icon: <LuFileUp size={15} />,
            complete: userForm.requiredDocs.every((d) => userForm.docsFiles[d.key]),
            content: <UserFormFields step="docs" {...fieldsProps} />,
          },
        ]
      : []),
  ];
  const roleName = userForm.ROLE_OPTIONS.find((option) => option.value === f.role)?.label;
  const departmentName = userForm.departments.find((d) => d.id === f.departmentId)?.name;
  const fullName = [f.name, f.paternalSurname, f.maternalSurname].map((part) => part.trim()).filter(Boolean).join(" ");

  return (
    <ITPage className="m-0! p-0! px-8! min-w-full! pb-12!"
      noPadding
      title={title}
      description={description}
      backAction={() => goBack("/employees")}
      icon={<LuUserPlus size={20} />}
      breadcrumbs={[
        { label: tt("employees:breadcrumb"), onClick: () => navigate("/employees") },
        { label: breadcrumb },
      ]}
    >
      {userForm.error && (
        <ITAlert
          variant="error"
          dismissible
          onDismiss={() => userForm.setError(null)}
        >
          {userForm.error}
        </ITAlert>
      )}


      <div onKeyDown={handleEnter} className="grid grid-cols-1 items-start gap-5 lg:grid-cols-[minmax(0,1fr)_320px]">
        <ITStack className="min-w-0" spacing={5}>
          {steps.map((section, index) => (
            <FormSection
              key={section.label}
              number={index + 1}
              title={section.label}
              description={section.description}
              icon={section.icon}
              help={
                section.label === tt("form.sectionPersonal")
                  ? "Estos datos alimentan el expediente, la credencial y los reportes de RH."
                  : section.label === tt("form.sectionAccess")
                    ? "El rol define a qué pantallas entra la persona; los permisos finos se ajustan en Roles."
                    : section.label === tt("form.sectionOrganization")
                      ? "Departamento y subárea se usan para filtros, reportes y aprobaciones."
                      : "La documentación es opcional; también puedes cargarla después desde el expediente."
              }
              complete={section.complete}
            >
              {section.content}
            </FormSection>
          ))}
        </ITStack>

        <LiveSummary total={steps.length} done={steps.filter((section) => section.complete).length}>
          <LiveSummaryRow label={tt("form.name")} value={fullName} />
          <LiveSummaryRow label={tt("form.username")} value={f.username.trim() ? `@${f.username.trim()}` : undefined} />
          <LiveSummaryRow label={tt("form.role")} value={roleName} />
          <LiveSummaryRow label={tt("form.department")} value={departmentName} />
          {userForm.showSchedule && <LiveSummaryRow label={tt("form.schedule")} value={userForm.schedules.find((item) => item.id === userForm.scheduleId)?.name} />}
          <LiveSummaryRow label={tt("form.email")} value={f.email.trim()} />
        </LiveSummary>
      </div>

      <StickyActions>
        <ITButton variant="outlined" color="secondary" className="tm-save-button" onClick={() => goBack("/employees")} disabled={userForm.saving}>
          {tt("form.cancel")}
        </ITButton>
        <ITButton variant="filled" color="primary" className="tm-save-button" onClick={handleFinish} disabled={userForm.saving}>
          {userForm.saving ? tt("form.saving") : isEdit ? tt("form.save") : tt("form.create")}
        </ITButton>
      </StickyActions>

    </ITPage>
    );
}
