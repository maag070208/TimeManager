import { useEffect, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { useDispatch, useSelector } from "react-redux";
import { dyn, i18n } from "@shared/i18n";
import { useParams } from "react-router-dom";
import { isStaffRole, useCan, useRolesCatalog, useTenantTodayKey, usersApi, type User, type UserRole } from "@entities/user";
import { scheduleApi, type Schedule } from "@entities/schedule";
import { departmentsApi, type Department } from "@entities/department";
import { personalApi, type DocumentType } from "@entities/hr";
import { validateEmail } from "@shared/validation";
import { describeClockSync, timeClockApi } from "@entities/time-clock";
import { showToast } from "@app/toast/toast.slice";
import type { AppDispatch, RootState } from "@app/store";
import { getSelectedTenant, tenantLoginUrl } from "@shared/api/tenant";
import { generatePassword } from "@shared/lib/password";
import type { CreatedAccess } from "@shared/ui/access-card";
import { errorMessage } from "@shared/api/errors";

export const ROLE_GUIDANCE: Record<
  UserRole,
  { title: string; summary: string; actions: string[] }
> = {
  GENERIC: {
    title: "form.roles.GENERIC.title",
    summary: "form.roles.GENERIC.summary",
    actions: ["form.roles.GENERIC.actions.0", "form.roles.GENERIC.actions.1"],
  },
  ADMIN: {
    title: "form.roles.ADMIN.title",
    summary: "form.roles.ADMIN.summary",
    actions: ["form.roles.ADMIN.actions.0", "form.roles.ADMIN.actions.1", "form.roles.ADMIN.actions.2"],
  },
  SUPPORT: {
    title: "form.roles.SUPPORT.title",
    summary: "form.roles.SUPPORT.summary",
    actions: ["form.roles.SUPPORT.actions.0", "form.roles.SUPPORT.actions.1", "form.roles.SUPPORT.actions.2"],
  },
  CLIENT_ADMIN: {
    title: "form.roles.CLIENT_ADMIN.title",
    summary: "form.roles.CLIENT_ADMIN.summary",
    actions: ["form.roles.CLIENT_ADMIN.actions.0", "form.roles.CLIENT_ADMIN.actions.1", "form.roles.CLIENT_ADMIN.actions.2"],
  },
  HUMAN_RESOURCES: {
    title: "form.roles.HUMAN_RESOURCES.title",
    summary: "form.roles.HUMAN_RESOURCES.summary",
    actions: ["form.roles.HUMAN_RESOURCES.actions.0", "form.roles.HUMAN_RESOURCES.actions.1", "form.roles.HUMAN_RESOURCES.actions.2"],
  },
  CLIENT_STAFF: {
    title: "form.roles.CLIENT_STAFF.title",
    summary: "form.roles.CLIENT_STAFF.summary",
    actions: ["form.roles.CLIENT_STAFF.actions.0", "form.roles.CLIENT_STAFF.actions.1", "form.roles.CLIENT_STAFF.actions.2"],
  },
};

export interface UserFormValues {
  username: string;
  email: string;
  password: string;
  name: string;
  middleName: string;
  paternalSurname: string;
  maternalSurname: string;
  role: UserRole;
  /** Roles adicionales (multi-rol). El principal es `role`. */
  roles: string[];
  employeeNumber: string;
  jobTitle: string;
  departmentId: string;
  subareaId: string;
}

/** Límites de caracteres por campo (los mismos que aplica la validación). */
const LIMITS = {
  username: { min: 3, max: 30 },
  password: { min: 12, max: 72 },
  name: { max: 100 },
  employeeNumber: { max: 30 },
  jobTitle: { max: 100 },
} as const;

const VALIDATED_FIELDS: (keyof UserFormValues)[] = [
  "username",
  "password",
  "email",
  "name",
  "paternalSurname",
  "employeeNumber",
  "jobTitle",
];

/** Nombre de usuario sugerido: primernombre.primerapellido, sin acentos ni espacios. */
const suggestUsername = (name: string, paternal: string): string => {
  const slug = (value: string) =>
    value
      .trim()
      .split(/\s+/)[0]
      .normalize("NFD")
      .replace(/[\u0300-\u036f]/g, "")
      .toLowerCase()
      .replace(/[^a-z0-9]/g, "");
  const first = slug(name);
  const last = slug(paternal);
  return first && last ? `${first}.${last}` : "";
};

/** Datos que no pueden repetirse entre usuarios. */
export type UniqueField = "username" | "email" | "employeeNumber";
export type UniqueState = "idle" | "checking" | "available" | "taken";
const UNIQUE_FIELDS: UniqueField[] = ["username", "email", "employeeNumber"];

/** Divide un nombre completo almacenado en "name" a sus campos separados (fallback para datos viejos). */
const splitStoredName = (full: string): Pick<UserFormValues, "name" | "middleName" | "paternalSurname" | "maternalSurname"> => {
  const parts = full.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 1) return { name: parts[0], middleName: "", paternalSurname: "", maternalSurname: "" };
  return {
    name: parts[0],
    middleName: "",
    paternalSurname: parts.slice(1).join(" "),
    maternalSurname: "",
  };
};

/** Resultado de guardar: `step` es el paso a mostrar si falla (`null` si no hay campo que señalar). */
/** `field` es el primer campo con error, para enfocarlo en el formulario. */
export type SubmitResult = { ok: true; access?: CreatedAccess } | { ok: false; step: number | null; field?: keyof UserFormValues };


/**
 * Formulario de cuenta. Sin argumentos toma el id de la ruta (`/employees/:id/account`,
 * `/employees/new`); el diálogo de edición le pasa el id explícito porque vive en la
 * lista, fuera de esa ruta.
 */
export const useUserForm = (userId?: string) => {
  const { id: routeId } = useParams<{ id: string }>();
  const id = userId ?? routeId;
  const isEdit = Boolean(id);
  const { t: tt } = useTranslation(["users", "common"]);
  const dispatch = useDispatch<AppDispatch>();
  const canWriteClock = useCan("time_clock.write");
  const canAssignSchedule = useCan("schedules.manage");
  const todayKey = useTenantTodayKey();
  // Dentro de un cliente solo se ofrecen roles de cliente (`staff`); ADMIN y
  // SUPPORT son del equipo CheckLab (el API también lo rechaza).
  const sessionUser = useSelector((s: RootState) => s.auth.user);
  const inClient = !!sessionUser?.tenant || !!getSelectedTenant();
  const rolesCatalog = useRolesCatalog().filter((role) => !inClient || role.staff);
  // Dar o quitar «Administrador del cliente» es solo del equipo CheckLab (el API también lo rechaza).
  const isPlatform = !!sessionUser && !sessionUser.tenant;
  const tenantSlug = sessionUser?.tenant?.slug ?? getSelectedTenant()?.slug ?? null;

  const [departments, setDepartments] = useState<Department[]>([]);
  const [schedules, setSchedules] = useState<Schedule[]>([]);
  const [scheduleId, setScheduleId] = useState("");
  const [form, setForm] = useState<UserFormValues>({
    username: "",
    email: "",
    password: userId ?? routeId ? "" : generatePassword(),
    name: "",
    middleName: "",
    paternalSurname: "",
    maternalSurname: "",
    role: "CLIENT_STAFF",
    roles: [],
    employeeNumber: "",
    jobTitle: "",
    departmentId: "",
    subareaId: "",
  });
  const [errors, setErrors] = useState<Record<string, string>>({});
  // Disponibilidad en vivo de los datos únicos (se consulta a la base con un pequeño retraso).
  const [uniqueness, setUniqueness] = useState<Record<UniqueField, UniqueState>>({ username: "idle", email: "idle", employeeNumber: "idle" });
  const uniqueTimers = useRef<Partial<Record<UniqueField, number>>>({});
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Documentación del alta (opcional): tipos marcados `required` en el catálogo.
  const [documentTypes, setDocumentTypes] = useState<DocumentType[]>([]);
  const [docsFiles, setDocsFiles] = useState<Record<string, File | null>>({});

  useEffect(() => {
    if (isEdit || !canAssignSchedule) return;
    scheduleApi
      .list()
      .then((list) => {
        const active = list.filter((schedule) => schedule.active);
        setSchedules(active);
        if (active.length === 1) setScheduleId((current) => current || active[0].id);
      })
      .catch(() => setSchedules([]));
  }, [isEdit, canAssignSchedule]);

  useEffect(() => {
    personalApi
      .documentTypes()
      .then(setDocumentTypes)
      .catch(() => setDocumentTypes([]));
  }, []);

  /** Cuenta tal como llegó del API (estado activo, nombre visible) para el encabezado y la baja. */
  const [loadedUser, setLoadedUser] = useState<User | null>(null);

  // El catálogo se vuelve a leer al regresar a la ventana: un departamento dado
  // de alta en Catálogos (otra pestaña) aparece sin recargar el formulario.
  useEffect(() => {
    const reload = () => {
      departmentsApi.list(true).then(setDepartments).catch(() => undefined);
    };
    window.addEventListener("focus", reload);
    return () => window.removeEventListener("focus", reload);
  }, []);

  useEffect(() => {
    departmentsApi
      .list(true)
      .then(setDepartments)
      .catch(() => setDepartments([]))
      .finally(() => setLoading(false));

    if (id) {
      usersApi
        .get(id)
        .then((u: User) => {
          setLoadedUser(u);
          const nameParts = splitStoredName(u.name);
          setForm({
            username: u.username,
            email: u.email ?? "",
            password: "",
            name: u.firstName ?? nameParts.name,
            middleName: u.middleName ?? nameParts.middleName ?? "",
            paternalSurname: u.paternalSurname ?? nameParts.paternalSurname ?? "",
            maternalSurname: u.maternalSurname ?? nameParts.maternalSurname ?? "",
            role: u.role,
            roles: (u.extraRoles ?? []).map((extra) => extra.role),
            employeeNumber: u.employeeNumber ?? "",
            jobTitle: u.jobTitle ?? "",
            departmentId: u.departmentId ?? "",
            subareaId: u.subareaId ?? "",
          });
        })
        .catch(() => {
          setError(i18n.t("users:form.errorLoad"));
        })
        .finally(() => setLoading(false));
    }
  }, [id]);

  const selectedDept = departments.find((d) => d.id === form.departmentId);

  // Los documentos que se ofrecen en el alta los marca RH en el catálogo (`required`).
  const requiredDocs = documentTypes
    .filter((d) => d.required && d.active)
    .map((d) => ({ key: d.id, label: d.name, typeId: d.id as string | null }));
  const setDocFile = (key: string, file: File | null) =>
    setDocsFiles((prev) => ({ ...prev, [key]: file }));
  /** La documentación del alta es opcional: solo se ofrece a roles con expediente. */
  const showDocs = !isEdit && isStaffRole(form.role) && requiredDocs.length > 0;
  /** En el alta se puede dejar asignado un horario desde hoy (solo a quien checa). */
  const showSchedule = !isEdit && canAssignSchedule && isStaffRole(form.role) && schedules.length > 0;
  const guidance = ROLE_GUIDANCE[form.role] ?? ROLE_GUIDANCE.GENERIC;
  const roleGuidance = {
    title: dyn(tt)(guidance.title),
    summary: dyn(tt)(guidance.summary),
    actions: guidance.actions.map((a) => dyn(tt)(a)),
  };

  /**
   * Pregunta a la base si el dato está libre. Solo cuando el valor es válido y
   * la cuenta lo edita aquí (si el expediente lo guarda, no se valida en vivo).
   */
  const checkUnique = (field: UniqueField, value: string, delay: number) => {
    window.clearTimeout(uniqueTimers.current[field]);
    const trimmed = value.trim();
    const editable = editsPerson || field === "username";
    if (!editable || !trimmed || validateField(field, value)) {
      setUniqueness((u) => ({ ...u, [field]: "idle" }));
      return;
    }
    setUniqueness((u) => ({ ...u, [field]: "checking" }));
    uniqueTimers.current[field] = window.setTimeout(async () => {
      try {
        const { available } = await usersApi.availability(field, trimmed, id);
        setUniqueness((u) => ({ ...u, [field]: available ? "available" : "taken" }));
        setFieldError(field, available ? null : i18n.t(`users:form.duplicate.${field}`));
      } catch {
        setUniqueness((u) => ({ ...u, [field]: "idle" }));
      }
    }, delay);
  };

  // Mientras la persona no escriba su propio usuario, se sugiere primernombre.primerapellido.
  const usernameTouched = useRef(false);

  const handleField = (field: keyof UserFormValues, value: string) => {
    if (field === "username") usernameTouched.current = true;
    setForm((f) => {
      const next = { ...f, [field]: value };
      if ((field === "name" || field === "paternalSurname") && !usernameTouched.current && !isEdit) {
        next.username = suggestUsername(next.name, next.paternalSurname);
        if (next.username) checkUnique("username", next.username, 450);
      }
      return next;
    });
    if (UNIQUE_FIELDS.includes(field as UniqueField)) checkUnique(field as UniqueField, value, 450);
    // Al escribir se limpia el error del campo; reaparece al salir (blur) o al guardar.
    setErrors((prev) => {
      if (!(field in prev)) return prev;
      const next = { ...prev };
      delete next[field];
      return next;
    });
  };

  const setFieldError = (field: keyof UserFormValues, message: string | null) => {
    setErrors((prev) => {
      if (!message) {
        if (!(field in prev)) return prev;
        const next = { ...prev };
        delete next[field];
        return next;
      }
      return { ...prev, [field]: message };
    });
  };

  /** Valida un solo campo (min/máx de caracteres, formato, obligatorios). */
  const validateField = (field: keyof UserFormValues, value: string): string | null => {
    const trimmed = value.trim();
    switch (field) {
      case "username":
        if (!trimmed) return i18n.t("users:form.validation.usernameRequired");
        if (trimmed.length < LIMITS.username.min)
          return i18n.t("users:form.validation.usernameMin", { min: LIMITS.username.min });
        if (trimmed.length > LIMITS.username.max)
          return i18n.t("users:form.validation.usernameMax", { max: LIMITS.username.max });
        return null;
      case "password":
        if (!isEdit && !value) return i18n.t("users:form.validation.passwordRequired");
        if (value && value.length < LIMITS.password.min)
          return i18n.t("users:form.validation.passwordMin", { min: LIMITS.password.min });
        if (value.length > LIMITS.password.max)
          return i18n.t("users:form.validation.passwordMax", { max: LIMITS.password.max });
        return null;
      case "paternalSurname":
        if (!isEdit && !trimmed) return i18n.t("users:form.validation.paternalSurnameRequired");
        return null;
      case "name":
        if (!trimmed) return i18n.t("users:form.validation.nameRequired");
        if (trimmed.length > LIMITS.name.max)
          return i18n.t("users:form.validation.nameMax", { max: LIMITS.name.max });
        return null;
      case "email":
        if (!trimmed) return null;
        if (trimmed.length > 254) return i18n.t("users:form.validation.emailMax", { max: 254 });
        return validateEmail(trimmed);
      case "employeeNumber":
        if (!isEdit && !trimmed) return i18n.t("users:form.validation.employeeNumberRequired");
        if (trimmed.length > LIMITS.employeeNumber.max)
          return i18n.t("users:form.validation.employeeNumberMax", { max: LIMITS.employeeNumber.max });
        return null;
      case "jobTitle":
        if (trimmed.length > LIMITS.jobTitle.max)
          return i18n.t("users:form.validation.jobTitleMax", { max: LIMITS.jobTitle.max });
        return null;
      default:
        return null;
    }
  };

  const handleBlur = (field: keyof UserFormValues) => {
    setFieldError(field, validateField(field, String(form[field] ?? "")));
    if (UNIQUE_FIELDS.includes(field as UniqueField)) checkUnique(field as UniqueField, String(form[field] ?? ""), 0);
  };

  const handleDepartmentChange = (value: string) => {
    setForm((f) => ({ ...f, departmentId: value, subareaId: "" }));
  };

  const canManageDepartments = useCan("departments.manage");
  const createDepartment = async (name: string) => {
    try {
      const created = await departmentsApi.create({ name });
      setDepartments((list) => [...list.filter((d) => d.id !== created.id), created]);
      handleDepartmentChange(created.id);
    } catch (e) {
      setError(errorMessage(e, i18n.t("common:errors.save")));
    }
  };

  /**
   * Campos que edita el expediente (`/employees/:id/edit`): identidad y datos
   * laborales. Este formulario solo los captura al dar de alta o para una cuenta
   * sin expediente; con expediente ni se validan ni se mandan.
   */
  const RECORD_FIELDS: (keyof UserFormValues)[] = ["name", "paternalSurname", "email", "employeeNumber", "jobTitle"];

  /** Paso del formulario en el que vive un campo (solo cuentan los pasos que se muestran). */
  const stepOfField = (field: keyof UserFormValues): number =>
    field === "username" || field === "password" ? (editsPerson ? 1 : 0) : 0;

  /** Valida los campos y devuelve los errores por campo (vacío si todo está bien). */
  const validate = (): Record<string, string> => {
    const e: Record<string, string> = {};
    for (const field of VALIDATED_FIELDS) {
      // Los campos que se editan en el expediente no se validan aquí: si algo
      // viniera mal del respaldo, el usuario no tendría dónde verlo ni corregirlo.
      if (!editsPerson && RECORD_FIELDS.includes(field)) continue;
      const err = validateField(field, String(form[field] ?? ""));
      if (err) e[field] = err;
    }
    setErrors(e);
    return e;
  };

  /**
   * Guarda la cuenta. Si falla, `step` indica el paso que contiene el primer
   * campo con error (o `null` si el error no es de un campo).
   */
  const handleSubmit = async (): Promise<SubmitResult> => {
    const fieldErrors = Object.keys(validate()) as (keyof UserFormValues)[];
    if (fieldErrors.length > 0) {
      return { ok: false, step: Math.min(...fieldErrors.map(stepOfField)), field: fieldErrors[0] };
    }

    const firstName = form.name.trim();
    setSaving(true);
    try {
      if (isEdit) {
        // Con expediente, la identidad y los datos laborales los guarda el
        // expediente: aquí no se mandan para no pisarlos desde dos lugares.
        await usersApi.update(id!, {
          username: form.username,
          ...(editsPerson
            ? {
                email: form.email || null,
                name: firstName,
                middleName: form.middleName || null,
                paternalSurname: form.paternalSurname || null,
                maternalSurname: form.maternalSurname || null,
              }
            : {}),
          role: form.role,
          roles: form.roles.filter((r) => r !== form.role),
          employeeNumber: form.employeeNumber || undefined,
          jobTitle: form.jobTitle,
          departmentId: form.departmentId || undefined,
          subareaId: form.subareaId || undefined,
        });
        if (form.password) await usersApi.changePassword(id!, form.password);
      } else {
        const created = await usersApi.create({
          username: form.username,
          email: form.email || undefined,
          password: form.password,
          name: firstName,
          middleName: form.middleName || undefined,
          paternalSurname: form.paternalSurname || undefined,
          maternalSurname: form.maternalSurname || undefined,
          role: form.role,
          roles: form.roles.filter((r) => r !== form.role),
          employeeNumber: form.employeeNumber || undefined,
          jobTitle: form.jobTitle || undefined,
          departmentId: form.departmentId || undefined,
          subareaId: form.subareaId || undefined,
        });
        // Documentación del alta (opcional): se sube solo lo que se haya elegido.
        let docsFailed: string | null = null;
        if (showDocs) {
          let uploaded = 0;
          for (const d of requiredDocs) {
            const file = docsFiles[d.key];
            if (file && d.typeId) {
              try {
                await personalApi.uploadDocument(created.id, d.typeId, file);
                uploaded += 1;
              } catch (uploadError) {
                // La persona ya quedó creada: el aviso no debe parecer que no se guardó.
                docsFailed = errorMessage(uploadError, i18n.t("users:form.docsFailed"));
              }
            }
          }
          // Correo de alta con los documentos adjuntos (fire-and-forget).
          if (uploaded > 0) {
            void personalApi.notifyRegistration(created.id).catch(() => undefined);
          }
        }
        let scheduleFailed: string | null = null;
        if (showSchedule && scheduleId) {
          try {
            await scheduleApi.assign({ scheduleId, userIds: [created.id], from: todayKey });
          } catch (assignError) {
            scheduleFailed = errorMessage(assignError, i18n.t("users:form.scheduleFailed"));
          }
        }
        // Alta en los relojes que aceptan escritura desde la web. Se espera el resultado
        // para mostrar UN solo toast: la pantalla guarda un único mensaje a la vez.
        let clockMessage: string | null = null;
        let clockOk = true;
        if (canWriteClock) {
          try {
            const { results } = await timeClockApi.employeeClockAltaAll(created.id);
            clockMessage = describeClockSync(results, "alta");
            clockOk = results.every((r) => r.ok);
          } catch {
            clockMessage = i18n.t("time-clock:clockSync.altaRequestFailed");
            clockOk = false;
          }
        }
        const saved = docsFailed ? i18n.t("users:form.createdWithoutDocs") : i18n.t("users:form.created");
        dispatch(
          showToast({
            message: [saved, clockMessage, docsFailed, scheduleFailed].filter(Boolean).join(" · "),
            type: clockOk && !docsFailed && !scheduleFailed ? "success" : "warning",
          })
        );
      }
      if (isEdit) {
        dispatch(showToast({ message: i18n.t("users:form.updated"), type: "success" }));
        return { ok: true };
      }
      return {
        ok: true,
        access: {
          name: [firstName, form.paternalSurname.trim()].filter(Boolean).join(" "),
          username: form.username.trim(),
          password: form.password,
          loginUrl: tenantSlug ? tenantLoginUrl(tenantSlug) : null,
        },
      };
    } catch (e: any) {
      const code: unknown = e?.code;
      const msg: string = errorMessage(e, i18n.t("common:errors.save"));
      // Duplicados que manda la API → error inline en el campo (en su paso) + toast.
      if (code === "EMAIL_TAKEN" || code === "USERNAME_TAKEN" || code === "EMPLOYEE_NUMBER_TAKEN") {
        const field: keyof UserFormValues =
          code === "EMAIL_TAKEN" ? "email" : code === "USERNAME_TAKEN" ? "username" : "employeeNumber";
        setFieldError(field, msg);
        dispatch(showToast({ message: msg, type: "error" }));
        return { ok: false, step: stepOfField(field), field };
      }
      setError(msg);
      return { ok: false, step: null };
    } finally {
      setSaving(false);
    }
  };

  const canSubmit =
    !!form.username && !!form.name && (isEdit || !!form.password);

  /**
   * ¿La cuenta tiene expediente de personal? Lo tiene si alguno de sus roles es
   * `staff`. Manda en la separación de pantallas: los datos de la persona
   * (nombre, correo, domicilio…) se editan en el expediente, y aquí solo se
   * capturan al dar de alta o para las cuentas sin expediente, que no tienen
   * otro lugar donde editarlos.
   */
  const hasRecord = isStaffRole(form.role) || form.roles.some((extra) => isStaffRole(extra));

  /**
   * ¿Este formulario edita los datos de la persona (nombre, apellidos, correo)?
   * Sí al dar de alta (se necesitan para crear la persona) y siempre que la
   * cuenta no tenga expediente, que es su único lugar. Si tiene expediente, esos
   * campos viven en `/employees/:id/edit` y aquí solo se muestran los laborales.
   */
  const editsPerson = !isEdit || !hasRecord;

  return {
    isEdit,
    id,
    hasRecord,
    editsPerson,
    loadedUser,
    departments,
    form,
    errors,
    uniqueness,
    handleField,
    handleBlur,
    handleDepartmentChange,
    createDepartment: canManageDepartments ? createDepartment : undefined,
    selectedDept,
    roleGuidance,
    loading,
    saving,
    error,
    setError,
    handleSubmit,
    schedules,
    scheduleId,
    setScheduleId,
    showSchedule,
    canSubmit,
    // Documentación del alta (opcional)
    showDocs,
    requiredDocs,
    docsFiles,
    setDocFile,
    tt,
    regeneratePassword: () => handleField("password", generatePassword()),
    ROLE_OPTIONS: rolesCatalog
      .filter((role) => role.active)
      .filter(
        (role) =>
          isPlatform ||
          role.key !== "CLIENT_ADMIN" ||
          loadedUser?.role === "CLIENT_ADMIN" ||
          (loadedUser?.extraRoles ?? []).some((extra) => extra.role === "CLIENT_ADMIN")
      )
      .map((role) => ({ value: role.key, label: role.name })),
  };
};