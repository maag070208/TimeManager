import { useState, type FormEvent } from "react";
import { useDispatch, useSelector } from "react-redux";
import { useTranslation } from "react-i18next";
import { ITAlert, ITButton, ITInput, ITText } from "@axzydev/axzy_ui_system";
import { LuCheck, LuCircle, LuKeyRound, LuLogOut } from "react-icons/lu";
import type { AppDispatch, RootState } from "@app/store";
import { authApi, forgetProvisionalPassword, logout, meThunk, provisionalPassword } from "@entities/user";
import LoginBrandPanel from "@features/auth/login/ui/LoginBrandPanel";
import { useLoginBranding } from "@features/auth/login/model/useLoginBranding";
import "@features/auth/login/ui/login.css";

const MIN_LENGTH = 12;

/**
 * Cambio obligatorio para quien entra con contraseña provisional. Ocupa toda la
 * pantalla con el mismo diseño del login (la app no se monta hasta guardar).
 * Si se acaba de entrar, la contraseña provisional ya se conoce y no se pide;
 * tras una recarga, o si el API la rechaza, aparece el campo para escribirla.
 */
export default function ForcePasswordChange() {
  const { t: tt } = useTranslation(["auth"]);
  const dispatch = useDispatch<AppDispatch>();
  const user = useSelector((s: RootState) => s.auth.user);
  const branding = useLoginBranding();
  const [knownCurrent] = useState(provisionalPassword);
  const [askCurrent, setAskCurrent] = useState(!knownCurrent);
  const [currentPassword, setCurrentPassword] = useState(knownCurrent ?? "");
  const [newPassword, setNewPassword] = useState("");
  const [confirm, setConfirm] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const rules = [
    { key: "length", ok: newPassword.length >= MIN_LENGTH, label: tt("forceChange.rules.length", { min: MIN_LENGTH }) },
    { key: "match", ok: !!confirm && newPassword === confirm, label: tt("forceChange.rules.match") },
    {
      key: "different",
      ok: !!newPassword && !!currentPassword && newPassword !== currentPassword,
      label: tt("forceChange.rules.different"),
    },
  ];
  const ready = !!currentPassword && rules.every((rule) => rule.ok);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!ready || saving) return;
    setError(null);
    setSaving(true);
    try {
      await authApi.changePassword(currentPassword, newPassword);
      forgetProvisionalPassword();
      await dispatch(meThunk()).unwrap();
    } catch (e: unknown) {
      const code = (e as { code?: string })?.code;
      if (code === "INVALID_PASSWORD") {
        forgetProvisionalPassword();
        setAskCurrent(true);
        setCurrentPassword("");
        setError(tt("forceChange.wrongCurrent"));
      } else {
        setError(code === "PASSWORD_UNCHANGED" ? tt("forceChange.same") : tt("forceChange.error"));
      }
    } finally {
      setSaving(false);
    }
  };

  const firstName = user?.name?.split(" ")[0];

  return (
    <div
      className="login-canvas flex min-h-screen items-center justify-center p-0 sm:p-8 lg:p-12"
      role="dialog"
      aria-modal="true"
      aria-labelledby="force-password-title"
    >
      <div className="login-card flex w-full flex-col overflow-hidden sm:rounded-[32px] lg:flex-row">
        <LoginBrandPanel branding={branding} />
        <section className="login-form-panel flex flex-1 items-center justify-center px-[24px] py-[40px] sm:px-[32px] lg:px-[40px] lg:py-[44px]">
          <div className="w-full max-w-[22rem]">
            <ITText as="span" className="login-badge inline-block rounded-full px-3 py-1 text-[10.5px] font-bold uppercase tracking-[0.14em]">
              {tt("forceChange.badge")}
            </ITText>
            <ITText
              as="h1"
              id="force-password-title"
              className="login-heading mt-6 text-[26px] font-extrabold tracking-tight sm:text-[30px] sm:leading-[1.1]"
            >
              {firstName ? tt("forceChange.titleNamed", { name: firstName }) : tt("forceChange.title")}
            </ITText>
            <ITText className="login-muted mt-2 block text-[13px] leading-relaxed">{tt("forceChange.subtitle")}</ITText>

            {!askCurrent && (
              <div className="mt-4 flex items-start gap-2 rounded-2xl border border-emerald-100 bg-emerald-50/70 px-3 py-2.5">
                <LuKeyRound aria-hidden size={15} className="mt-0.5 shrink-0 text-emerald-600" />
                <ITText className="!text-[12px] leading-snug !text-emerald-800">{tt("forceChange.currentKnown")}</ITText>
              </div>
            )}

            {error && (
              <div className="mt-4">
                <ITAlert variant="error">{error}</ITAlert>
              </div>
            )}

            <form onSubmit={submit} className="mt-5 space-y-4" noValidate>
              {askCurrent && (
                <ITInput
                  name="currentPassword"
                  size="lg"
                  type="password"
                  label={tt("forceChange.current")}
                  value={currentPassword}
                  onChange={(e: React.ChangeEvent<HTMLInputElement>) => setCurrentPassword(e.target.value)}
                  autoFocus
                />
              )}
              <ITInput
                name="newPassword"
                size="lg"
                type="password"
                label={tt("forceChange.new")}
                value={newPassword}
                onChange={(e: React.ChangeEvent<HTMLInputElement>) => setNewPassword(e.target.value)}
                autoFocus={!askCurrent}
              />
              <ITInput
                name="confirm"
                size="lg"
                type="password"
                label={tt("forceChange.confirm")}
                value={confirm}
                onChange={(e: React.ChangeEvent<HTMLInputElement>) => setConfirm(e.target.value)}
              />

              <ul className="space-y-1.5" aria-live="polite">
                {rules.map((rule) => (
                  <li key={rule.key} className="flex items-center gap-2">
                    {rule.ok ? (
                      <LuCheck aria-hidden size={14} className="text-emerald-600" />
                    ) : (
                      <LuCircle aria-hidden size={12} className="mx-px text-slate-300" />
                    )}
                    <ITText
                      as="span"
                      className={`!text-[12px] ${rule.ok ? "font-semibold !text-emerald-700" : "!text-slate-500"}`}
                    >
                      {rule.label}
                    </ITText>
                  </li>
                ))}
              </ul>

              <ITButton
                type="submit"
                variant="filled"
                color="primary"
                size="lg"
                disabled={saving || !ready}
                className="login-submit w-full py-3"
              >
                <ITText as="span" className="text-sm font-bold">
                  {saving ? tt("forceChange.saving") : tt("forceChange.submit")}
                </ITText>
              </ITButton>
            </form>

            <button
              type="button"
              onClick={() => dispatch(logout())}
              className="login-muted mt-5 flex w-full items-center justify-center gap-1.5 text-[12px] font-semibold hover:underline"
            >
              <LuLogOut aria-hidden size={13} />
              {tt("forceChange.logout")}
            </button>
          </div>
        </section>
      </div>
    </div>
  );
}
