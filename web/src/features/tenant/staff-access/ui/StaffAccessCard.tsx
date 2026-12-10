import { useState } from "react";
import { ITButton, ITText } from "@axzydev/axzy_ui_system";
import { LuCheck, LuCopy, LuLink } from "react-icons/lu";
import { useTranslation } from "react-i18next";
import { useTenantSlug } from "@entities/user";
import { tenantLoginUrl } from "@shared/api/tenant";

/** Enlace y código de acceso de la empresa, para que RH se los pase a su personal. */
export default function StaffAccessCard() {
  const { t } = useTranslation("employees");
  const slug = useTenantSlug();
  const [copied, setCopied] = useState<"url" | "code" | null>(null);
  if (!slug) return null;
  const url = tenantLoginUrl(slug);

  const copy = async (what: "url" | "code", text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(what);
    } catch {
      setCopied(null);
    }
  };

  const copyButton = (what: "url" | "code", text: string) => (
    <ITButton variant="outlined" color="secondary" size="sm" className="tm-row-button shrink-0" onClick={() => void copy(what, text)}>
      <span className="flex items-center gap-1 text-[12px] font-bold">
        {copied === what ? <LuCheck size={13} /> : <LuCopy size={13} />}
        {copied === what ? t("access.copied") : t("access.copy")}
      </span>
    </ITButton>
  );

  return (
    <section data-tour="staff-access" className="flex flex-col gap-3 rounded-2xl border border-slate-200 bg-white px-4 py-3 lg:flex-row lg:items-center lg:justify-between">
      <div className="flex items-start gap-3">
        <span className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-xl bg-blue-50 text-blue-600">
          <LuLink size={15} />
        </span>
        <div>
          <ITText className="block !text-[13px] font-bold !text-slate-800">{t("access.title")}</ITText>
          <ITText className="block !text-[12px] !text-slate-500">{t("access.text")}</ITText>
        </div>
      </div>
      <div className="flex flex-wrap items-center gap-2">
        <code className="rounded-lg bg-slate-50 px-2.5 py-1.5 text-[12px] text-slate-700 ring-1 ring-slate-200">{url.replace(/^https?:\/\//, "")}</code>
        {copyButton("url", url)}
        <span className="text-[12px] text-slate-500">
          {t("access.code")} <strong className="text-slate-800">{slug}</strong>
        </span>
        {copyButton("code", slug)}
      </div>
    </section>
  );
}
