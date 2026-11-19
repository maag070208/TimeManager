import { useState } from "react";
import { ITAlert, ITButton, ITInput, ITText } from "@axzydev/axzy_ui_system";
import { LuKeyRound, LuShieldCheck } from "react-icons/lu";
import { useTranslation } from "react-i18next";
import { useDispatch } from "react-redux";
import type { AppDispatch } from "@app/store";
import { authApi, sessionEstablished } from "@entities/user";
import { errorMessage } from "@shared/api/errors";
import "./login.css";

interface Props {
  challengeToken: string;
  /** La sesión ya se marcó autenticada: la página navega al inicio. */
  onDone: () => void;
  /** Vuelve al formulario de credenciales (el reto de 5 min se descarta). */
  onCancel: () => void;
}

/**
 * Segundo paso del login de plataforma con TOTP activo: código de 6 dígitos o,
 * si perdió el teléfono, uno de los códigos de respaldo (un solo uso).
 */
export default function TotpVerifyStep({ challengeToken, onDone, onCancel }: Props) {
  const { t: tt } = useTranslation(["auth"]);
  const dispatch = useDispatch<AppDispatch>();
  const [code, setCode] = useState("");
  const [useBackup, setUseBackup] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const ready = useBackup ? code.trim().length >= 8 : code.trim().length === 6;

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!ready || busy) return;
    setBusy(true);
    setError(null);
    try {
      const result = await authApi.totpVerify(challengeToken, code.trim());
      dispatch(sessionEstablished(result));
      onDone();
    } catch (cause) {
      setError(errorMessage(cause, tt("totp.verify.error")));
    } finally {
      setBusy(false);
    }
  };

  const switchMode = () => {
    setUseBackup((backup) => !backup);
    setCode("");
    setError(null);
  };

  return (
    <section className="login-form-panel flex flex-1 items-center justify-center px-[24px] py-[40px] sm:px-[32px] lg:px-[40px] lg:py-[44px]">
      <div className="w-full max-w-[22rem]">
        <ITText as="span" className="login-badge inline-block rounded-full px-3 py-1 text-[10.5px] font-bold uppercase tracking-[0.14em]">
          {tt("totp.badge")}
        </ITText>
        <span className="mt-6 flex h-11 w-11 items-center justify-center rounded-2xl bg-emerald-50 text-emerald-600">
          {useBackup ? <LuKeyRound size={22} /> : <LuShieldCheck size={22} />}
        </span>
        <ITText as="h1" className="login-heading mt-3 text-[26px] font-extrabold tracking-tight sm:text-[30px] sm:leading-[1.1]">
          {useBackup ? tt("totp.verify.backupTitle") : tt("totp.verify.title")}
        </ITText>
        <ITText className="login-muted mt-2 block text-[13px] leading-relaxed">
          {useBackup ? tt("totp.verify.backupHint") : tt("totp.verify.subtitle")}
        </ITText>

        {error && (
          <div className="mt-4">
            <ITAlert variant="error">{error}</ITAlert>
          </div>
        )}

        <form onSubmit={submit} className="mt-6 space-y-4" noValidate>
          <ITInput
            name={useBackup ? "backupCode" : "totpCode"}
            size="lg"
            type="text"
            label={useBackup ? tt("totp.verify.backupLabel") : tt("totp.verify.codeLabel")}
            placeholder={useBackup ? tt("totp.verify.backupPlaceholder") : tt("totp.verify.codePlaceholder")}
            value={code}
            onChange={(event: React.ChangeEvent<HTMLInputElement>) => {
              const value = event.target.value.toLowerCase();
              setCode(useBackup ? value.replace(/[^a-z0-9-]/g, "").slice(0, 9) : value.replace(/\D/g, "").slice(0, 6));
            }}
            maxLength={useBackup ? 9 : 6}
            autoFocus
          />
          <ITButton
            type="submit"
            variant="filled"
            color="primary"
            size="lg"
            disabled={busy || !ready}
            className="login-submit w-full flex items-center justify-center gap-2 py-3"
          >
            <ITText as="span" className="text-sm font-bold">
              {busy ? tt("totp.verify.verifying") : tt("totp.verify.verify")}
            </ITText>
          </ITButton>
        </form>

        <button
          type="button"
          onClick={switchMode}
          className="login-muted mt-5 flex w-full items-center justify-center gap-1 text-[12px] font-semibold hover:underline"
        >
          {useBackup ? tt("totp.verify.useAuthenticator") : tt("totp.verify.useBackup")}
        </button>
        <button
          type="button"
          onClick={onCancel}
          className="login-muted mt-2 flex w-full items-center justify-center gap-1 text-[12px] font-semibold hover:underline"
        >
          {tt("totp.cancel")}
        </button>
      </div>
    </section>
  );
}
