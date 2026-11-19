import { useState } from "react";
import {
  ITAlert,
  ITBadget,
  ITButton,
  ITConfirmDialog,
  ITInput,
  ITText,
  ITToast,
} from "@axzydev/axzy_ui_system";
import { ITPage } from "@shared/ui/page";
import { PanelCard } from "@shared/ui/panel-card";
import { LuCopy, LuKeyRound, LuShieldCheck, LuShieldOff } from "react-icons/lu";
import { useTranslation } from "react-i18next";
import { useDispatch, useSelector } from "react-redux";
import { Navigate, useNavigate } from "react-router-dom";
import type { AppDispatch, RootState } from "@app/store";
import { authApi, logout } from "@entities/user";
import { errorMessage } from "@shared/api/errors";

/** Códigos de respaldo en una cuadrícula de dos columnas, copiables de una vez. */
function BackupCodes({ codes }: { codes: string[] }) {
  const { t: tt } = useTranslation(["auth"]);
  const [copied, setCopied] = useState(false);
  const copyAll = async () => {
    try {
      await navigator.clipboard.writeText(codes.join("\n"));
      setCopied(true);
      setTimeout(() => setCopied(false), 1600);
    } catch {
      /* portapapeles bloqueado: los códigos quedan visibles para copiarlos a mano */
    }
  };
  return (
    <div className="flex flex-col gap-2">
      <div className="grid grid-cols-2 gap-2">
        {codes.map((value) => (
          <code
            key={value}
            className="rounded-lg border border-slate-200 bg-slate-50 px-2 py-2 text-center text-[13px] font-semibold tracking-wide text-slate-800"
          >
            {value}
          </code>
        ))}
      </div>
      <ITButton type="button" variant="outlined" color="primary" size="sm" onClick={() => void copyAll()}>
        <span className="inline-flex items-center gap-2 text-[12.5px] font-bold">
          <LuCopy aria-hidden size={14} />
          {copied ? tt("totp.enroll.copied") : tt("totp.enroll.backupCopyAll")}
        </span>
      </ITButton>
    </div>
  );
}

/**
 * Seguridad de la cuenta del equipo de plataforma: estado del 2FA TOTP, rotar
 * los códigos de respaldo y desactivarlo (contraseña + código vigente). La
 * sesión solo se cierra al desactivar, porque sin 2FA la plataforma ya no
 * deja operar: el siguiente inicio de sesión pide configurarla otra vez.
 */
export default function SecurityPage() {
  const { t: tt } = useTranslation(["auth"]);
  const dispatch = useDispatch<AppDispatch>();
  const navigate = useNavigate();
  const user = useSelector((s: RootState) => s.auth.user);
  const enabled = user?.totpEnabled === true;

  const [backupPassword, setBackupPassword] = useState("");
  const [backupCode, setBackupCode] = useState("");
  const [backupBusy, setBackupBusy] = useState(false);
  const [backupError, setBackupError] = useState<string | null>(null);
  const [newCodes, setNewCodes] = useState<string[] | null>(null);

  const [disablePassword, setDisablePassword] = useState("");
  const [disableCode, setDisableCode] = useState("");
  const [disableBusy, setDisableBusy] = useState(false);
  const [disableError, setDisableError] = useState<string | null>(null);
  const [confirmDisable, setConfirmDisable] = useState(false);
  const [toast, setToast] = useState<string | null>(null);

  // Las cuentas de cliente no tienen 2FA: esta pantalla es de la plataforma.
  if (user && user.tenant != null) return <Navigate to="/" replace />;

  const rotate = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!backupPassword || !backupCode || backupBusy) return;
    setBackupBusy(true);
    setBackupError(null);
    try {
      const result = await authApi.totpBackupCodes(backupPassword, backupCode.trim());
      setNewCodes(result.backupCodes);
      setBackupPassword("");
      setBackupCode("");
      setToast(tt("totp.security.backupDone"));
    } catch (cause) {
      setBackupError(errorMessage(cause, tt("totp.security.error")));
    } finally {
      setBackupBusy(false);
    }
  };

  const disable = async () => {
    setConfirmDisable(false);
    if (disableBusy) return;
    setDisableBusy(true);
    setDisableError(null);
    try {
      await authApi.totpDisable(disablePassword, disableCode.trim());
      // Sin 2FA la cuenta de plataforma no puede operar: se cierra la sesión y
      // el siguiente inicio de sesión la lleva a configurarla.
      dispatch(logout());
      navigate("/login", { replace: true });
    } catch (cause) {
      setDisableError(errorMessage(cause, tt("totp.security.error")));
    } finally {
      setDisableBusy(false);
    }
  };

  const leaveToEnroll = () => {
    dispatch(logout());
    navigate("/login", { replace: true });
  };

  return (
    <ITPage title={tt("totp.security.title")} description={tt("totp.security.description")} icon={<LuShieldCheck size={20} />}>
      <div className="flex max-w-3xl flex-col gap-4 pb-12">
        <PanelCard>
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-start gap-3">
              <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-emerald-50 text-emerald-600">
                {enabled ? <LuShieldCheck size={20} /> : <LuShieldOff size={20} />}
              </span>
              <div className="min-w-0">
                <ITText className="block !text-[14px] font-bold !text-slate-800">
                  {enabled ? tt("totp.security.enabled") : tt("totp.security.disabled")}
                </ITText>
                <ITText className="block !text-[12.5px] !text-slate-500">
                  {enabled ? tt("totp.security.enabledText") : tt("totp.security.disabledText")}
                </ITText>
              </div>
            </div>
            <ITBadget color={enabled ? "success" : "warning"} size="sm">
              {enabled ? tt("totp.security.statusOn") : tt("totp.security.statusOff")}
            </ITBadget>
          </div>
          {!enabled && (
            <ITButton variant="filled" color="primary" className="mt-4 w-full sm:w-auto" onClick={leaveToEnroll}>
              {tt("totp.security.logoutToEnroll")}
            </ITButton>
          )}
        </PanelCard>

        {enabled && (
          <>
            <PanelCard
              icon={<LuKeyRound size={16} />}
              title={tt("totp.security.backupTitle")}
              description={tt("totp.security.backupText")}
            >
              <form onSubmit={rotate} className="flex flex-col gap-3" noValidate>
                <ITInput
                  name="backupPassword"
                  type="password"
                  label={tt("totp.security.passwordLabel")}
                  value={backupPassword}
                  onChange={(event: React.ChangeEvent<HTMLInputElement>) => setBackupPassword(event.target.value)}
                />
                <ITInput
                  name="backupCode"
                  size="md"
                  label={tt("totp.security.codeLabel")}
                  placeholder={tt("totp.security.codePlaceholder")}
                  value={backupCode}
                  onChange={(event: React.ChangeEvent<HTMLInputElement>) => setBackupCode(event.target.value)}
                  maxLength={9}
                />
                {backupError && <ITAlert variant="error">{backupError}</ITAlert>}
                {newCodes && (
                  <div className="rounded-xl border border-emerald-100 bg-emerald-50/50 p-3">
                    <ITText className="mb-2 block !text-[12.5px] font-semibold !text-emerald-800">
                      {tt("totp.security.backupDone")}
                    </ITText>
                    <BackupCodes codes={newCodes} />
                  </div>
                )}
                <ITButton
                  type="submit"
                  variant="outlined"
                  color="primary"
                  disabled={backupBusy || !backupPassword || !backupCode}
                >
                  {tt("totp.security.backupAction")}
                </ITButton>
              </form>
            </PanelCard>

            <PanelCard
              icon={<LuShieldOff size={16} />}
              title={tt("totp.security.disableTitle")}
              description={tt("totp.security.disableText")}
            >
              <form
                onSubmit={(event) => {
                  event.preventDefault();
                  if (disablePassword && disableCode) setConfirmDisable(true);
                }}
                className="flex flex-col gap-3"
                noValidate
              >
                <ITInput
                  name="disablePassword"
                  type="password"
                  label={tt("totp.security.passwordLabel")}
                  value={disablePassword}
                  onChange={(event: React.ChangeEvent<HTMLInputElement>) => setDisablePassword(event.target.value)}
                />
                <ITInput
                  name="disableCode"
                  size="md"
                  label={tt("totp.security.codeLabel")}
                  placeholder={tt("totp.security.codePlaceholder")}
                  value={disableCode}
                  onChange={(event: React.ChangeEvent<HTMLInputElement>) => setDisableCode(event.target.value)}
                  maxLength={9}
                />
                {disableError && <ITAlert variant="error">{disableError}</ITAlert>}
                <ITButton
                  type="submit"
                  variant="outlined"
                  color="error"
                  disabled={disableBusy || !disablePassword || !disableCode}
                >
                  {tt("totp.security.disableAction")}
                </ITButton>
              </form>
            </PanelCard>
          </>
        )}
      </div>

      <ITConfirmDialog
        isOpen={confirmDisable}
        onClose={() => setConfirmDisable(false)}
        onConfirm={() => void disable()}
        title={tt("totp.security.disableConfirmTitle")}
        message={tt("totp.security.disableConfirmText")}
        confirmLabel={tt("totp.security.disableConfirmAction")}
        cancelLabel={tt("totp.security.cancel")}
        variant="warning"
        loading={disableBusy}
      />
      {toast && <ITToast message={toast} type="success" position="bottom-center" duration={2500} onClose={() => setToast(null)} />}
    </ITPage>
  );
}
