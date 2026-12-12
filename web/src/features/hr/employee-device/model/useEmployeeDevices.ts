import { useCallback, useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { nomApi, type UserDevices } from "@entities/nom";
import { errorMessage } from "@shared/api/errors";

/** Teléfono registrado de una persona: exigirlo, aprobar uno nuevo o darlo de baja. */
export const useEmployeeDevices = (userId: string) => {
  const { t } = useTranslation("employees");
  const [data, setData] = useState<UserDevices | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setData(await nomApi.userDevices(userId));
    } catch (cause) {
      setError(errorMessage(cause, t("device.errors.load")));
    }
  }, [userId, t]);

  useEffect(() => {
    void load();
  }, [load]);

  const run = async (key: string, action: () => Promise<unknown>, fallback: string) => {
    setBusy(key);
    setError(null);
    try {
      await action();
      await load();
    } catch (cause) {
      setError(errorMessage(cause, fallback));
    } finally {
      setBusy(null);
    }
  };

  return {
    data,
    busy,
    error,
    setError,
    setRequired: (required: boolean) =>
      run("required", () => nomApi.setDeviceRequired(userId, required), t("device.errors.save")),
    approve: (id: string) => run(id, () => nomApi.approveDevice(id), t("device.errors.save")),
    revoke: (id: string) => run(id, () => nomApi.revokeDevice(id), t("device.errors.save")),
  };
};
