import { useEffect, useState } from "react";
import * as QRCode from "qrcode";
import { ITAlert, ITButton, ITInput, ITText } from "@axzydev/axzy_ui_system";
import { LuCopy, LuShieldCheck } from "react-icons/lu";
import { useTranslation } from "react-i18next";
import { useDispatch } from "react-redux";
import type { AppDispatch } from "@app/store";
import { authApi, sessionEstablished, type TotpConfirmedLogin, type TotpEnrollResponse } from "@entities/user";
import { errorMessage } from "@shared/api/errors";
import "./login.css";

interface Props {
  enrollmentToken: string;
  /** La sesión ya se marcó autenticada: la página navega al inicio. */
  onDone: () => void;
  /** Vuelve al formulario de credenciales (el reto de 5 min se descarta). */
  onCancel: () => void;
}

/**
 * Primer paso del login de plataforma sin TOTP: muestra el QR del autenticador,
 * el secreto copiable y confirma con el primer código. Al confirmar enseña los
 * 8 códigos de respaldo (una sola vez) y hasta entonces la sesión queda lista.
 */
export default function TotpEnrollStep({ enrollmentToken, onDone, onCancel }: Props) {
  const { t: tt } = useTranslation(["auth"]);
  const dispatch = useDispatch<AppDispatch>();
  const [data, setData] = useState<TotpEnrollResponse | null>(null);
  const [qr, setQr] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [code, setCode] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [confirmed, setConfirmed] = useState<TotpConfirmedLogin | null>(null);
  const [copied, setCopied] = useState<string | null>(null);

  useEffect(() => {
    let alive = true;
    authApi
      .totpEnroll(enrollmentToken)
      .then(async (next) => {
        // El QR se genera aquí (data URL), sin depender de un servicio externo.
        const dataUrl = await QRCode.toDataURL(next.otpauthUri, {
          width: 220,
          margin: 1,
          errorCorrectionLevel: "M",
        });
        if (!alive) return;
        setData(next);
        setQr(dataUrl);
      })
      .catch((cause) => {
        if (alive) setLoadError(errorMessage(cause, tt("totp.enroll.loadError")));
      })
      .finally(() => {
        if (alive) setLoading(false);
      });
    return () => {
      alive = false;
    };
  }, [enrollmentToken, tt]);

  const copy = async (value: string, key: string) => {
    try {
      await navigator.clipboard.writeText(value);
      setCopied(key);
      setTimeout(() => setCopied(null), 1600);
    } catch {
      /* el portapapeles puede estar bloqueado: queda visible para copiar a mano */
    }
  };

  const confirm = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!data || busy || code.trim().length < 6) return;
    setBusy(true);
    setError(null);
    try {
      const result = await authApi.totpConfirm(enrollmentToken, code.trim());
      setConfirmed(result);
    } catch (cause) {
      setError(errorMessage(cause, tt("totp.enroll.confirmError")));
    } finally {
      setBusy(false);
    }
  };

  const finish = () => {
    if (!confirmed) return;
    dispatch(sessionEstablished(confirmed));
    onDone();
  };

  const backup = confirmed?.backupCodes ?? [];
  const heading = confirmed ? tt("totp.enroll.backupTitle") : tt("totp.enroll.title");
  const subtitle = confirmed ? tt("totp.enroll.backupText") : tt("totp.enroll.subtitle");

  return (
    <section className="login-form-panel flex flex-1 items-center justify-center px-[24px] py-[40px] sm:px-[32px] lg:px-[40px] lg:py-[44px]">
      <div className="w-full max-w-[22rem]">
        <ITText as="span" className="login-badge inline-block rounded-full px-3 py-1 text-[10.5px] font-bold uppercase tracking-[0.14em]">
          {tt("totp.badge")}
        </ITText>
        <ITText as="h1" className="login-heading mt-6 text-[26px] font-extrabold tracking-tight sm:text-[30px] sm:leading-[1.1]">
          {heading}
        </ITText>
        <ITText className="login-muted mt-2 block text-[13px] leading-relaxed">{subtitle}</ITText>

        {error && (
          <div className="mt-4">
            <ITAlert variant="error">{error}</ITAlert>
          </div>
        )}
        {loadError && (
          <div className="mt-4">
            <ITAlert variant="error">{loadError}</ITAlert>
          </div>
        )}

        {confirmed ? (
          <div className="mt-6 space-y-4">
            <div className="grid grid-cols-2 gap-2">
              {backup.map((value) => (
                <code
                  key={value}
                  className="rounded-lg border border-slate-200 bg-slate-50 px-2 py-2 text-center text-[13px] font-semibold tracking-wide text-slate-800"
                >
                  {value}
                </code>
              ))}
            </div>
            <ITButton
              type="button"
              variant="outlined"
              color="primary"
              className="w-full"
              onClick={() => void copy(backup.join("\n"), "all")}
            >
              <span className="inline-flex items-center justify-center gap-2 text-[13px] font-bold">
                <LuCopy aria-hidden size={14} />
                {copied === "all" ? tt("totp.enroll.copied") : tt("totp.enroll.backupCopyAll")}
              </span>
            </ITButton>
            <ITButton type="button" variant="filled" color="primary" size="lg" className="login-submit w-full" onClick={finish}>
              <span className="text-sm font-bold">{tt("totp.enroll.backupContinue")}</span>
            </ITButton>
          </div>
        ) : loadError ? null : loading || !data ? (
          <div className="mt-6 flex flex-col items-center gap-3">
            <span className="flex h-11 w-11 items-center justify-center rounded-2xl bg-emerald-50 text-emerald-600">
              <LuShieldCheck size={22} />
            </span>
            <ITText className="login-muted text-[12.5px]">{tt("totp.enroll.loading")}</ITText>
          </div>
        ) : (
          <div className="mt-6 space-y-4">
            {qr && (
              <img
                src={qr}
                alt={tt("totp.enroll.qrAlt")}
                width={180}
                height={180}
                className="mx-auto h-[180px] w-[180px] rounded-xl border border-slate-200 bg-white p-2"
              />
            )}
            <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3">
              <ITText className="block !text-[11px] font-bold uppercase tracking-wide !text-slate-500">
                {tt("totp.enroll.secretLabel")}
              </ITText>
              <div className="mt-1 flex items-center gap-2">
                <code className="min-w-0 flex-1 break-all text-[12.5px] font-semibold text-slate-800">{data.secret}</code>
                <ITButton type="button" variant="text" color="primary" size="sm" onClick={() => void copy(data.secret, "secret")}>
                  {copied === "secret" ? tt("totp.enroll.copied") : tt("totp.enroll.copy")}
                </ITButton>
              </div>
            </div>
            <form onSubmit={confirm} className="space-y-4" noValidate>
              <ITInput
                name="totpCode"
                size="lg"
                type="text"
                label={tt("totp.enroll.codeLabel")}
                placeholder={tt("totp.enroll.codePlaceholder")}
                value={code}
                onChange={(event: React.ChangeEvent<HTMLInputElement>) => setCode(event.target.value.replace(/\D/g, "").slice(0, 6))}
                maxLength={6}
                autoFocus
              />
              <ITButton
                type="submit"
                variant="filled"
                color="primary"
                size="lg"
                disabled={busy || code.trim().length < 6}
                className="login-submit w-full flex items-center justify-center gap-2 py-3"
              >
                <ITText as="span" className="text-sm font-bold">
                  {busy ? tt("totp.enroll.confirming") : tt("totp.enroll.confirm")}
                </ITText>
              </ITButton>
            </form>
          </div>
        )}

        {!confirmed && (
          <button
            type="button"
            onClick={onCancel}
            className="login-muted mt-5 flex w-full items-center justify-center gap-1 text-[12px] font-semibold hover:underline"
          >
            {tt("totp.cancel")}
          </button>
        )}
      </div>
    </section>
  );
}
