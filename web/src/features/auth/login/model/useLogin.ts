import { useState } from "react";
import { useDispatch, useSelector } from "react-redux";
import { useTranslation } from "react-i18next";
import { clearTotp, isTotpChallenge, loginThunk } from "@entities/user";
import type { AppDispatch, RootState } from "@app/store";
import { i18n } from "@shared/i18n";
import { tenantSlugFromLocation } from "@shared/api/tenant";
import { resetBreadcrumbTrail } from "@shared/lib/breadcrumb-trail";

export const useLogin = () => {
  const dispatch = useDispatch<AppDispatch>();
  const totp = useSelector((s: RootState) => s.auth.totp);
  const { t: tt } = useTranslation(["auth"]);
  const [tenantSlug] = useState(() => tenantSlugFromLocation());
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errors, setErrors] = useState<{ username?: string; password?: string }>({});
  const [deactivatedMsg, setDeactivatedMsg] = useState<string | null>(null);
  /** Falló el acceso de plataforma: quizá es alguien de una empresa cliente. */
  const [platformMiss, setPlatformMiss] = useState(false);
  const [toast, setToast] = useState<{
    message: string;
    type: "error" | "success";
  } | null>(null);

  const validate = (): boolean => {
    const e: { username?: string; password?: string } = {};
    if (!username.trim()) e.username = i18n.t("auth:login.validation.usernameRequired");
    else if (username.trim().length < 3) e.username = i18n.t("auth:login.validation.usernameMin", { min: 3 });
    if (!password) e.password = i18n.t("auth:login.validation.passwordRequired");
    else if (password.length < 6) e.password = i18n.t("auth:login.validation.passwordMin", { min: 6 });
    setErrors(e);
    return Object.keys(e).length === 0;
  };

  const handleSubmit = async (e: React.FormEvent): Promise<boolean> => {
    e.preventDefault();
    if (!validate()) return false;
    setIsSubmitting(true);
    setDeactivatedMsg(null);
    setPlatformMiss(false);
    resetBreadcrumbTrail();
    const action = await dispatch(loginThunk({ username, password, tenant: tenantSlug }));
    if (loginThunk.fulfilled.match(action)) {
      // Con un reto de 2FA todavía no hay sesión: la página muestra el paso
      // (`enroll`/`verify`) y solo se navega al confirmarlo.
      if (isTotpChallenge(action.payload)) {
        setIsSubmitting(false);
        return false;
      }
      return true;
    }
    setIsSubmitting(false);
    // Diferenciamos cuenta dada de baja vs credenciales inválidas.
    const rejected = action.payload as unknown;
    if (
      rejected &&
      typeof rejected === "object" &&
      "code" in (rejected as Record<string, unknown>)
    ) {
      const code = (rejected as { code?: string }).code;
      if (code === "TENANT_SUSPENDED") {
        setDeactivatedMsg(i18n.t("auth:login.tenantSuspended"));
        return false;
      }
      if (code === "ACCOUNT_DEACTIVATED") {
        const reason = (rejected as { details?: { reason?: string } }).details?.reason;
        setDeactivatedMsg(
          reason
            ? i18n.t("auth:login.deactivatedWithReason", { reason })
            : i18n.t("auth:login.deactivated")
        );
        return false;
      }
    }
    if (!tenantSlug) setPlatformMiss(true);
    setToast({ message: tt("login.invalidCredentials"), type: "error" });
    return false;
  };

  const canSubmit = !!username && !!password;
  const cancelTotp = () => {
    dispatch(clearTotp());
    setIsSubmitting(false);
  };

  return {
    totp,
    cancelTotp,
    tenantSlug,
    username,
    password,
    setUsername,
    setPassword,
    errors,
    isSubmitting,
    canSubmit,
    deactivatedMsg,
    platformMiss,
    toast,
    dismissToast: () => setToast(null),
    handleSubmit,
  };
};