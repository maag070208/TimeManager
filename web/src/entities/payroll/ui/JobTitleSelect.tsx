import { useEffect, useMemo, useState } from "react";
import { ITSearchSelect } from "@axzydev/axzy_ui_system";
import { payrollApi } from "../api/payrollApi";

interface Props {
  name: string;
  label: string;
  value: string;
  onChange: (value: string) => void;
  error?: string;
}

/**
 * Puesto de una persona: se elige del catálogo de puestos o se escribe uno
 * nuevo, que el API da de alta en el catálogo (sin salario) al guardar.
 */
export default function JobTitleSelect({ name, label, value, onChange, error }: Props) {
  const [query, setQuery] = useState("");
  const [known, setKnown] = useState<string[]>([]);

  useEffect(() => {
    let alive = true;
    payrollApi
      .positions()
      .then((rows) => alive && setKnown(rows.filter((row) => row.active).map((row) => row.name)))
      .catch(() => undefined);
    return () => { alive = false; };
  }, []);

  const options = useMemo(() => {
    const typed = query.trim();
    const titles = [...new Set([value, ...known].filter(Boolean))].sort((a, b) => a.localeCompare(b));
    const isNew = typed && !titles.some((title) => title.toLowerCase() === typed.toLowerCase());
    return [
      ...(isNew ? [{ value: typed, label: `Nuevo puesto «${typed}»` }] : []),
      ...titles.map((title) => ({ value: title, label: title })),
    ];
  }, [known, query, value]);

  return (
    <ITSearchSelect
      name={name}
      label={label}
      value={value}
      options={options}
      placeholder="Elige o escribe un puesto"
      error={error}
      onSearch={setQuery}
      onChange={(next: string | number) => {
        onChange(String(next));
        setQuery("");
      }}
      onClear={() => onChange("")}
    />
  );
}
