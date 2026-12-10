import { useState } from "react";
import { authApi } from "@entities/user";
import { openLoginPage, platformCompanyLoginUrl, tenantLoginUrl } from "@shared/api/tenant";
import { ITAlert, ITButton, ITInput, ITToast, ITText } from "@axzydev/axzy_ui_system";
import { Link, useSearchParams } from "react-router-dom";
import { LuArrowLeft, LuArrowRight, LuBuilding2, LuLogIn, LuUser } from "react-icons/lu";
import { useTranslation } from "react-i18next";
import "./login.css";

interface LoginFormProps {
  /** Cliente del subdominio; `null` = acceso de plataforma. */
  tenantSlug?: string | null;
  tenantName?: string | null;
  tenantChecking?: boolean;
  tenantInvalid?: boolean;
  username: string;
  password: string;
  setUsername: React.Dispatch<React.SetStateAction<string>>;
  setPassword: React.Dispatch<React.SetStateAction<string>>;
  errors: { username?: string; password?: string };
  deactivatedMsg?: string | null;
  /** El acceso de plataforma falló: se sugiere entrar con el código de la empresa. */
  platformMiss?: boolean;
  isSubmitting: boolean;
  canSubmit: boolean;
  toast: { message: string; type: "error" | "success" } | null;
  dismissToast: () => void;
  onSubmit: (e: React.FormEvent) => void;
}

export default function LoginForm({
  tenantSlug,
  tenantName,
  tenantChecking,
  tenantInvalid,
  username,
  password,
  setUsername,
  setPassword,
  errors,
  deactivatedMsg,
  platformMiss,
  isSubmitting,
  canSubmit,
  toast,
  dismissToast,
  onSubmit,
}: LoginFormProps) {
  const { t: tt } = useTranslation(["auth"]);
  const [searchParams] = useSearchParams();
  const [companyCode, setCompanyCode] = useState("");
  const [adminMode, setAdminMode] = useState(() => searchParams.has("admin"));
  const [companyError, setCompanyError] = useState<string | null>(null);
  const [companyChecking, setCompanyChecking] = useState(false);
  const showCompanyForm = !tenantSlug && !adminMode;

  const goToCompany = async (event: React.FormEvent) => {
    event.preventDefault();
    const code = companyCode.trim().toLowerCase();
    if (!code) return;
    setCompanyError(null);
    setCompanyChecking(true);
    const branding = await authApi.branding(code).catch(() => null);
    setCompanyChecking(false);
    if (!branding?.slug) {
      setCompanyError(tt("login.company.notFound", { code }));
      return;
    }
    openLoginPage(tenantLoginUrl(branding.slug));
  };
  const shortTenant = tenantName?.replace(/^Cliente\s+(E2E\s+)?/i, "") ?? tenantName;
  return (
    <>
      <section className="login-form-panel flex flex-1 items-center justify-center px-[24px] py-[40px] sm:px-[32px] lg:px-[40px] lg:py-[44px]">
        <div className="w-full max-w-[22rem]">
          <ITText as="span" className="login-badge login-rise inline-block rounded-full px-3 py-1 text-[10.5px] font-bold uppercase tracking-[0.14em]">
            {tt("login.badge")}
          </ITText>

          <ITText as="h1" className="login-heading mt-6 text-[26px] font-extrabold tracking-tight sm:text-[30px] sm:leading-[1.1]">
            {tt("login.title")}
          </ITText>
          {!showCompanyForm && (
            <ITText className="login-muted login-rise login-rise-2 mt-2 block text-[13px] leading-relaxed">{tt("login.subtitle")}</ITText>
          )}
          <div className="mt-3 flex flex-wrap items-center gap-2">
            {tenantSlug ? (
              tenantChecking ? (
                <ITText as="span" className="login-muted text-[12px]">{tt("login.tenantChecking")}</ITText>
              ) : tenantInvalid ? (
                <ITText as="span" className="rounded-full bg-red-50 px-2.5 py-1 text-[11.5px] font-semibold text-red-700">
                  {tt("login.tenantInvalid")}
                </ITText>
              ) : (
                <ITText as="span" className="rounded-full bg-emerald-50 px-2.5 py-1 text-[11.5px] font-semibold text-emerald-700">
                  {tt("login.tenantAccess", { name: tenantName ?? tenantSlug })}
                </ITText>
              )
            ) : (
              <ITText as="span" className="login-muted text-[12px]">{adminMode ? tt("login.platform") : tt("login.company.intro")}</ITText>
            )}
          </div>
          {tenantInvalid && (
            <div className="mt-4">
              <ITAlert variant="warning">{tt("login.tenantInvalidHint")}</ITAlert>
              <button
                type="button"
                onClick={() => openLoginPage(platformCompanyLoginUrl())}
                className="login-muted mt-3 inline-block text-[12px] font-semibold underline-offset-4 hover:underline"
              >
                {tt("login.company.retry")} →
              </button>
            </div>
          )}

          {deactivatedMsg && (
            <div className="mt-6">
              <ITAlert variant="warning">{deactivatedMsg}</ITAlert>
            </div>
          )}

          {showCompanyForm ? (
            <>
              <form onSubmit={goToCompany} className="bento-stagger mt-6 space-y-4" noValidate>
                <div>
                  <ITInput
                    name="companyCode"
                    size="lg"
                    label={tt("login.company.label")}
                    placeholder={tt("login.company.placeholder")}
                    value={companyCode}
                    onChange={(event) => {
                      setCompanyCode(event.target.value);
                      setCompanyError(null);
                    }}
                    autoFocus
                    iconRight={<LuBuilding2 aria-hidden size={16} />}
                    aria-invalid={!!companyError}
                  />
                  <ITText as="span" role={companyError ? "alert" : undefined} className={`mt-1.5 block !text-[12px] ${companyError ? "!text-red-600" : "!text-slate-500"}`}>
                    {companyError ?? tt("login.company.help")}
                  </ITText>
                </div>
                <ITButton
                  type="submit"
                  variant="filled"
                  color="primary"
                  size="lg"
                  disabled={!companyCode.trim() || companyChecking}
                  className="login-submit w-full flex items-center justify-center gap-2 py-3"
                >
                  <ITText as="span" className="flex items-center justify-center gap-2 text-sm font-bold">
                    {companyChecking ? tt("login.company.checking") : tt("login.company.go")}
                    <LuArrowRight aria-hidden size={16} />
                  </ITText>
                </ITButton>
              </form>
              <div className="mt-6 border-t border-slate-200 pt-4 text-center">
                <button
                  type="button"
                  onClick={() => setAdminMode(true)}
                  className="login-muted text-[12px] font-semibold underline-offset-4 hover:underline"
                >
                  {tt("login.adminLink")}
                </button>
              </div>
            </>
          ) : (
            <>
              {platformMiss && !tenantSlug && (
                <div className="mt-6 rounded-2xl border border-amber-300 bg-amber-50/70 p-3">
                  <ITText role="alert" className="block !text-[12px] font-semibold !text-amber-800">
                    {tt("login.company.missHint")}
                  </ITText>
                  <button
                    type="button"
                    onClick={() => setAdminMode(false)}
                    className="mt-2 text-[12px] font-bold text-amber-900 underline underline-offset-4"
                  >
                    {tt("login.company.useCode")}
                  </button>
                </div>
              )}
          <form onSubmit={onSubmit} className="bento-stagger mt-6 space-y-4" noValidate>
              <div>
                <ITInput
                  name="username"
                  size="lg"
                  label={tenantSlug ? tt("login.userLabelTenant") : tt("login.userLabel")}
                  value={username}
                  onChange={(e) => setUsername(e.target.value)}
                  placeholder="admin"
                  autoFocus
                  iconRight={<LuUser aria-hidden size={16} />}
                  aria-invalid={!!errors.username}
                />
                {errors.username && (
                  <ITText as="span" role="alert" className="text-red-500 text-xs mt-1 block">
                    {errors.username}
                  </ITText>
                )}
              </div>
              <div>
                <ITInput
                  name="password"
                  size="lg"
                  type="password"
                  label={tt("login.passwordLabel")}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="••••••••"
                  aria-invalid={!!errors.password}
                />
                {errors.password && (
                  <ITText as="span" role="alert" className="text-red-500 text-xs mt-1 block">
                    {errors.password}
                  </ITText>
                )}
              </div>
  
              <ITButton
                type="submit"
                variant="filled"
                color="primary"
                size="lg"
                disabled={isSubmitting || !canSubmit}
                className="login-submit w-full flex items-center justify-center gap-2 py-3"
              >
                <ITText as="span" className="flex items-center justify-center gap-2 text-sm font-bold">
                  <LuLogIn aria-hidden size={16} className="login-submit-icon" />
                  {isSubmitting
                    ? tt("login.submitting")
                    : tenantSlug && tenantName
                      ? tt("login.submitTenant", { name: shortTenant })
                      : tt("login.submit")}
                </ITText>
              </ITButton>
            </form>
  
              {tenantSlug ? (
                <button
                  type="button"
                  onClick={() => openLoginPage(platformCompanyLoginUrl())}
                  className="login-muted mt-5 flex w-full items-center justify-center gap-1 text-[12px] font-semibold hover:underline"
                >
                  {tt("login.tenantSwitch")}
                </button>
              ) : (
                <button
                  type="button"
                  onClick={() => setAdminMode(false)}
                  className="login-muted mt-5 flex w-full items-center justify-center gap-1 text-[12px] font-semibold hover:underline"
                >
                  <LuArrowLeft aria-hidden size={13} /> {tt("login.company.useCode")}
                </button>
              )}
            </>
          )}

          <footer className="login-muted mt-8 flex items-center justify-between text-[11.5px]">
            <ITText as="span">{tt("login.footer")}</ITText>
            <ITText as="span" className="font-medium">v{__APP_VERSION__}{__APP_COMMIT__ ? ` · ${__APP_COMMIT__}` : ""}</ITText>
          </footer>
          <div className="mt-6 text-center">
            <Link to="/landing" className="login-muted text-[12px] font-semibold underline-offset-4 hover:underline">
              Conoce CheckLab
            </Link>
          </div>
        </div>
      </section>

      {toast && (
        <ITToast
          message={toast.message}
          type={toast.type}
          position="bottom-center"
          duration={2500}
          onClose={dismissToast}
        />
      )}
    </>
  );
}
