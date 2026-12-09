import { useMemo, useState } from "react";
import { ITSearchSelect, ITText } from "@axzydev/axzy_ui_system";
import { useTranslation } from "react-i18next";
import type { Department } from "@entities/department";

const NEW_PREFIX = "__new__:";

interface Props {
  label: string;
  value: string;
  departments: Department[];
  onChange: (value: string) => void;
  /** Con `departments.manage`: alta del departamento escrito, sin salir del formulario. */
  onCreate?: (name: string) => Promise<void>;
}

/** Departamento de la persona: se elige del catálogo o, quien puede, se da de alta ahí mismo. */
export default function DepartmentSelect({ label, value, departments, onChange, onCreate }: Props) {
  const { t } = useTranslation("users");
  const [query, setQuery] = useState("");
  const [creating, setCreating] = useState(false);

  const options = useMemo(() => {
    const active = departments.filter((d) => d.active);
    const typed = query.trim();
    const isNew = !!onCreate && !!typed && !active.some((d) => d.name.toLowerCase() === typed.toLowerCase());
    return [
      ...(isNew ? [{ value: `${NEW_PREFIX}${typed}`, label: t("form.newDepartment", { name: typed }) }] : []),
      ...active.map((d) => ({ value: d.id, label: d.name })),
    ];
  }, [departments, onCreate, query, t]);

  const handle = async (next: string | number) => {
    const picked = String(next);
    setQuery("");
    if (picked.startsWith(NEW_PREFIX) && onCreate) {
      setCreating(true);
      try {
        await onCreate(picked.slice(NEW_PREFIX.length));
      } finally {
        setCreating(false);
      }
      return;
    }
    onChange(picked);
  };

  return (
    <div>
      <ITSearchSelect
        name="u_dept"
        label={label}
        value={value}
        options={options}
        disabled={creating}
        placeholder={onCreate ? t("form.departmentPlaceholderCreate") : t("form.departmentPlaceholder")}
        onSearch={setQuery}
        onChange={(next: string | number) => void handle(next)}
        onClear={() => onChange("")}
      />
      {!onCreate && (
        <ITText as="span" className="mt-1 block !text-[11px] text-slate-500">
          {t("form.departmentMissingHint")}
        </ITText>
      )}
    </div>
  );
}
