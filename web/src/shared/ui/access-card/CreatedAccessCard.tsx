import { useState } from "react";
import { useTranslation } from "react-i18next";
import { ITButton, ITCard, ITText } from "@axzydev/axzy_ui_system";
import { LuCheck, LuCopy, LuMessageCircle, LuUserPlus } from "react-icons/lu";

/** Accesos de una persona recién creada (la contraseña es provisional). */
export interface CreatedAccess {
  name: string;
  username: string;
  password: string;
  loginUrl: string | null;
}

interface Props {
  access: CreatedAccess;
  onDone?: () => void;
  onAnother?: () => void;
  doneLabel?: string;
}

/** Accesos de la persona recién dada de alta, listos para compartirle. */
export default function CreatedAccessCard({ access, onDone, onAnother, doneLabel }: Props) {
  const { t } = useTranslation("users");
  const [copied, setCopied] = useState<string | null>(null);

  const rows = [
    ...(access.loginUrl ? [{ id: "link", label: t("form.access.link"), value: access.loginUrl }] : []),
    { id: "username", label: t("form.access.username"), value: access.username },
    { id: "password", label: t("form.access.password"), value: access.password },
  ];
  const message = [t("form.access.message", { name: access.name }), ...rows.map((row) => `${row.label}: ${row.value}`)].join("\n");

  const copy = async (id: string, text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(id);
    } catch {
      setCopied(null);
    }
  };

  return (
    <ITCard contentClassName="!p-6 lg:!p-8" className="max-w-[720px]">
      <div className="flex items-center gap-4">
        <span className="flex h-12 w-12 shrink-0 items-center justify-center rounded-full bg-emerald-100 text-emerald-700">
          <LuCheck size={24} strokeWidth={3} />
        </span>
        <div className="min-w-0">
          <ITText as="h2" className="m-0 truncate !text-[22px] font-extrabold !text-slate-900">
            {t("form.access.title", { name: access.name })}
          </ITText>
          <ITText className="!text-[13px] text-slate-500">{t("form.access.subtitle")}</ITText>
        </div>
      </div>

      <ul className="mt-6 flex flex-col gap-2">
        {rows.map((row) => (
          <li key={row.id} className="flex items-center justify-between gap-3 rounded-2xl bg-slate-50 px-4 py-3">
            <div className="min-w-0">
              <span className="block text-[10.5px] font-semibold uppercase tracking-[0.08em] text-slate-500">{row.label}</span>
              <span className="block break-all font-mono text-[16px] font-bold text-slate-900">{row.value}</span>
            </div>
            <ITButton
              variant="outlined"
              color="secondary"
              className="tm-icon-button shrink-0"
              ariaLabel={t("form.access.copyOne", { label: row.label })}
              title={t("form.access.copyOne", { label: row.label })}
              onClick={() => void copy(row.id, row.value)}
            >
              {copied === row.id ? <LuCheck size={14} /> : <LuCopy size={14} />}
            </ITButton>
          </li>
        ))}
      </ul>

      <ITText className="mt-3 block !text-[12.5px] text-slate-600">{t("form.access.onlyNow")}</ITText>

      <div className="mt-6 flex flex-wrap gap-2">
        <ITButton variant="filled" color="primary" onClick={() => void copy("all", message)}>
          <span className="flex items-center gap-1.5">
            {copied === "all" ? <LuCheck aria-hidden size={14} /> : <LuCopy aria-hidden size={14} />}
            {t(copied === "all" ? "form.access.copied" : "form.access.copy")}
          </span>
        </ITButton>
        <ITButton
          variant="outlined"
          color="secondary"
          onClick={() => window.open(`https://wa.me/?text=${encodeURIComponent(message)}`, "_blank", "noopener")}
        >
          <span className="flex items-center gap-1.5">
            <LuMessageCircle aria-hidden size={14} />
            {t("form.access.whatsapp")}
          </span>
        </ITButton>
        {onDone && (
          <ITButton variant="outlined" color="secondary" onClick={onDone}>
            {doneLabel ?? t("form.access.done")}
          </ITButton>
        )}
        {onAnother && (
          <ITButton variant="text" color="primary" onClick={onAnother}>
            <span className="flex items-center gap-1.5">
              <LuUserPlus aria-hidden size={14} />
              {t("form.access.another")}
            </span>
          </ITButton>
        )}
      </div>
    </ITCard>
  );
}
