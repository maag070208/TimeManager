import { useSelector } from "react-redux";
import { ITButton, ITText } from "@axzydev/axzy_ui_system";
import { LuCirclePause, LuShieldAlert } from "react-icons/lu";
import { useTranslation } from "react-i18next";
import { Navigate, useNavigate } from "react-router-dom";
import type { RootState } from "@app/store";
import { LoginForm, TotpEnrollStep, TotpVerifyStep, useLogin } from "@features/auth/login";
import LoginBrandPanel from "@features/auth/login/ui/LoginBrandPanel";
import { useLoginBrandingState } from "@features/auth/login/model/useLoginBranding";
import "@features/auth/login/ui/login.css";

export default function LoginPage() {
  const navigate = useNavigate();
  const { token, totp } = useSelector((s: RootState) => s.auth);
  const { t: tt } = useTranslation(["auth"]);
  const login = useLogin();
  const tenant = useLoginBrandingState();
  const tenantInvalid = Boolean(tenant.slug) && !tenant.loading && !tenant.branding?.slug;
  const tenantSuspended = Boolean(tenant.slug) && !tenant.loading && Boolean(tenant.branding?.suspended);

  if (token) return <Navigate to="/" replace />;

  const handleSubmit = async (e: React.FormEvent) => {
    if (tenantInvalid) return;
    const ok = await login.handleSubmit(e);
    if (ok) navigate("/", { replace: true });
  };

  // Un reto de 2FA de plataforma reemplaza el formulario; la sesión se marca
  // autenticada solo al confirmar el alta o verificar el código.
  if (totp) {
    return (
      <div className="login-canvas flex min-h-screen items-center justify-center p-0 sm:p-8 lg:p-12">
        <div
          className="login-card flex w-full flex-col overflow-hidden sm:rounded-[32px] lg:flex-row"
          style={{ maxWidth: "980px" }}
        >
          <LoginBrandPanel branding={tenant.branding} />
          {totp.stage === "enroll" ? (
            <TotpEnrollStep enrollmentToken={totp.token} onDone={() => navigate("/", { replace: true })} onCancel={login.cancelTotp} />
          ) : (
            <TotpVerifyStep challengeToken={totp.token} onDone={() => navigate("/", { replace: true })} onCancel={login.cancelTotp} />
          )}
        </div>
      </div>
    );
  }

  return (
    <div className="login-canvas flex min-h-screen items-center justify-center p-0 sm:p-8 lg:p-12">
      <div
        className="login-card flex w-full flex-col overflow-hidden sm:rounded-[32px] lg:flex-row"
        style={{ maxWidth: "980px" }}
      >
        <LoginBrandPanel branding={tenant.branding} />
        {tenant.slug && tenant.loading ? (
          <section className="login-form-panel flex flex-1 items-center justify-center px-[24px] py-[40px] sm:px-[32px] lg:px-[40px] lg:py-[44px]">
            <div className="w-full max-w-[22rem]">
              <ITText as="span" className="login-badge inline-block rounded-full px-3 py-1 text-[10.5px] font-bold uppercase tracking-[0.14em]">
                {`Validando cliente`}
              </ITText>
              <ITText as="h1" className="login-heading mt-6 text-[26px] font-extrabold tracking-tight sm:text-[30px]">
                Un momento…
              </ITText>
              <ITText className="login-muted mt-2 block text-[13px]">Estamos validando el acceso del cliente.</ITText>
            </div>
          </section>
        ) : tenantSuspended ? (
          <section className="login-form-panel flex flex-1 items-center justify-center px-[24px] py-[40px] sm:px-[32px] lg:px-[40px] lg:py-[44px]">
            <div className="w-full max-w-[22rem]">
              <ITText as="span" className="inline-block rounded-full !bg-amber-50 px-3 py-1 text-[10.5px] font-bold uppercase tracking-[0.14em] !text-amber-700">
                {tt("login.suspended.badge")}
              </ITText>
              <span className="mt-6 flex h-11 w-11 items-center justify-center rounded-2xl bg-amber-50 text-amber-600">
                <LuCirclePause size={22} />
              </span>
              <ITText as="h1" className="login-heading mt-3 text-[26px] font-extrabold tracking-tight sm:text-[28px]">
                {tt("login.suspended.title", { name: tenant.branding?.name ?? tenant.slug })}
              </ITText>
              <ITText className="login-muted mt-2 block text-[13px] leading-relaxed">{tt("login.tenantSuspended")}</ITText>
              <ITText className="login-muted mt-4 block text-[12px] leading-relaxed">{tt("login.suspended.hint")}</ITText>
            </div>
          </section>
        ) : tenantInvalid ? (
          <section className="login-form-panel flex flex-1 items-center justify-center px-[24px] py-[40px] sm:px-[32px] lg:px-[40px] lg:py-[44px]">
            <div className="w-full max-w-[22rem]">
              <ITText as="span" className="login-badge inline-block rounded-full px-3 py-1 text-[10.5px] font-bold uppercase tracking-[0.14em]">
                Acceso no disponible
              </ITText>
              <span className="mt-6 flex h-11 w-11 items-center justify-center rounded-2xl bg-amber-50 text-amber-600">
                <LuShieldAlert size={22} />
              </span>
              <ITText as="h1" className="login-heading mt-3 text-[26px] font-extrabold tracking-tight sm:text-[28px]">
                {tt("login.company.missingTitle")}
              </ITText>
              <ITText className="login-muted mt-2 block text-[13px] leading-relaxed">
                {tt("login.company.missingText", { code: tenant.slug })}
              </ITText>
              <ITButton
                variant="filled"
                color="primary"
                className="tm-save-button mt-6 w-full"
                onClick={() => window.location.assign("/#/login")}
              >
                {tt("login.company.retry")}
              </ITButton>
            </div>
          </section>
        ) : (
        <LoginForm
          tenantSlug={login.tenantSlug}
          tenantName={tenant.branding?.name ?? null}
          tenantChecking={tenant.loading}
          tenantInvalid={tenantInvalid}
          username={login.username}
          password={login.password}
          setUsername={login.setUsername}
          setPassword={login.setPassword}
          errors={login.errors}
          deactivatedMsg={login.deactivatedMsg}
          platformMiss={login.platformMiss}
          isSubmitting={login.isSubmitting}
          canSubmit={login.canSubmit && !tenantInvalid}
          toast={login.toast}
          dismissToast={login.dismissToast}
          onSubmit={handleSubmit}
        />
        )}
      </div>
    </div>
  );
}
