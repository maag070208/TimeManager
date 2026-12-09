import { useMemo, useState } from "react";
import { ITSearchSelect } from "@axzydev/axzy_ui_system";

interface Props {
  name: string;
  label: string;
  value: string;
  onChange: (value: string) => void;
  /** Cargos ya usados en otros puestos de nómina (sugerencias). */
  known: string[];
}

/**
 * Cargo de un puesto de nómina: texto libre y opcional. Sugiere los cargos ya
 * usados y deja escribir uno nuevo; sin esto el primer puesto no tenía de dónde
 * elegir.
 */
export default function JobTitleSelect({ name, label, value, onChange, known }: Props) {
  const [query, setQuery] = useState("");
  const options = useMemo(() => {
    const typed = query.trim();
    const titles = [...new Set([value, ...known].filter(Boolean))].sort((a, b) => a.localeCompare(b));
    const isNew = typed && !titles.some((title) => title.toLowerCase() === typed.toLowerCase());
    return [
      ...(isNew ? [{ value: typed, label: `Usar «${typed}»` }] : []),
      ...titles.map((title) => ({ value: title, label: title })),
    ];
  }, [known, query, value]);

  return (
    <ITSearchSelect
      name={name}
      label={label}
      value={value}
      options={options}
      placeholder="Escribe o elige un cargo (opcional)"
      onSearch={setQuery}
      onChange={(next: string | number) => {
        onChange(String(next));
        setQuery("");
      }}
      onClear={() => onChange("")}
    />
  );
}
