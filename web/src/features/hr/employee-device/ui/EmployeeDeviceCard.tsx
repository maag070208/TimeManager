import { ITAlert, ITBadget, ITButton, ITCard, ITCheckbox, ITText } from "@axzydev/axzy_ui_system";
import { LuCheck, LuFingerprint, LuSmartphone, LuX } from "react-icons/lu";
import { useTranslation } from "react-i18next";
import { useCan, useTenantTimezone } from "@entities/user";
import type { UserDevice } from "@entities/nom";
import { ContentSkeleton } from "@shared/ui/content-skeleton";
import { useEmployeeDevices } from "../model/useEmployeeDevices";

const STATUS_COLOR: Record<UserDevice["status"], "success" | "warning" | "secondary"> = {
  ACTIVE: "success",
  PENDING: "warning",
  REVOKED: "secondary",
};

/**
 * Teléfono con el que la persona checa desde la app. Con «exigir teléfono
 * registrado» solo checa desde el teléfono activo, con huella o Face ID.
 */
export const EmployeeDeviceCard = ({ userId }: { userId: string }) => {
  const { t } = useTranslation("employees");
  const timezone = useTenantTimezone();
  const canWrite = useCan("time_clock.write");
  const fx = useEmployeeDevices(userId);
  const when = (iso: string | null) =>
    iso ? new Date(iso).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short", timeZone: timezone }) : "—";

  if (!fx.data) {
    return fx.error ? <ITAlert variant="error">{fx.error}</ITAlert> : <ContentSkeleton />;
  }
  const { required, devices } = fx.data;
  const pending = devices.some((device) => device.status === "PENDING");

  return (
    <ITCard>
      <div className="flex flex-col gap-4">
        {fx.error && (
          <ITAlert variant="error" dismissible onDismiss={() => fx.setError(null)}>
            {fx.error}
          </ITAlert>
        )}

        <ITCheckbox
          name="requireRegisteredDevice"
          checked={required}
          disabled={!canWrite || fx.busy === "required"}
          onChange={() => void fx.setRequired(!required)}
          label={t("device.require")}
        />
        <ITText muted className="!text-[12px]">{t("device.requireHint")}</ITText>

        {required && !devices.some((device) => device.status === "ACTIVE") && (
          <ITAlert variant="warning">{t("device.noActive")}</ITAlert>
        )}
        {pending && <ITAlert variant="info">{t("device.pendingHint")}</ITAlert>}

        {devices.length === 0 ? (
          <ITText muted className="!text-[12.5px]">{t("device.empty")}</ITText>
        ) : (
          <ul className="flex flex-col divide-y divide-slate-100">
            {devices.map((device) => (
              <li key={device.id} className="flex flex-wrap items-center gap-3 py-3">
                <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-slate-100 text-slate-600">
                  <LuSmartphone size={16} />
                </span>
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <ITText className="font-semibold !text-[13px]">
                      {device.model ?? t(`device.platform.${device.platform}`, { defaultValue: device.platform })}
                    </ITText>
                    <ITBadget color={STATUS_COLOR[device.status]} size="sm">{t(`device.status.${device.status}`)}</ITBadget>
                    {device.biometric && (
                      <span className="flex items-center gap-1 text-[11px] text-emerald-700">
                        <LuFingerprint size={12} /> {t("device.biometric")}
                      </span>
                    )}
                  </div>
                  <ITText muted className="!text-[11.5px]">
                    {t("device.registered", { date: when(device.createdAt) })}
                    {device.lastUsedAt ? ` · ${t("device.lastUsed", { date: when(device.lastUsedAt) })}` : ""}
                  </ITText>
                </div>
                {canWrite && device.status === "PENDING" && (
                  <ITButton size="sm" variant="filled" color="primary" className="tm-row-button" disabled={fx.busy !== null} onClick={() => void fx.approve(device.id)}>
                    <span className="flex items-center gap-1"><LuCheck size={13} />{t("device.approve")}</span>
                  </ITButton>
                )}
                {canWrite && device.status !== "REVOKED" && (
                  <ITButton size="sm" variant="outlined" color="error" className="tm-row-button" disabled={fx.busy !== null} onClick={() => void fx.revoke(device.id)}>
                    <span className="flex items-center gap-1"><LuX size={13} />{t("device.revoke")}</span>
                  </ITButton>
                )}
              </li>
            ))}
          </ul>
        )}
      </div>
    </ITCard>
  );
};
