import { useState } from "react";
import { ITDataTable, ITSkeleton, type ITDataTableProps } from "@axzydev/axzy_ui_system";
import { useTranslation } from "react-i18next";

/** Filas fantasma: el indicador de carga de las tablas (en lugar del spinner del design system). */
const TableSkeleton = () => {
  const { t } = useTranslation("common");
  return (
    <div role="status" aria-busy="true" aria-label={t("loading")} className="flex w-64 max-w-full flex-col gap-2.5">
      {[100, 82, 92, 70].map((width) => (
        <ITSkeleton key={width} variant="rectangular" height={14} width={`${width}%`} className="rounded-md" />
      ))}
    </div>
  );
};

type DataTableProps<T extends Record<string, unknown>> = ITDataTableProps<T> & {
  /**
   * Datos de los que lee `fetchData`. `ITDataTable` no vuelve a pedir datos cuando
   * `fetchData` cambia; con esto, cada vez que este valor cambia (por identidad)
   * recarga la página actual sin perder página ni orden. Debe ser estable entre renders.
   */
  refreshOn?: unknown;
};

/** `ITDataTable` con el esqueleto de la app como indicador de carga. */
export default function DataTable<T extends Record<string, unknown>>({ refreshOn, reloadTrigger, ...props }: DataTableProps<T>) {
  const [seen, setSeen] = useState({ value: refreshOn, version: 0 });
  if (seen.value !== refreshOn) setSeen({ value: refreshOn, version: seen.version + 1 });
  const trigger = refreshOn === undefined ? reloadTrigger : `${String(reloadTrigger ?? "")}:${seen.version}`;
  return (
    <div data-tour="table" className="contents">
      <ITDataTable<T> loadingIndicator={<TableSkeleton />} reloadTrigger={trigger} {...props} />
    </div>
  );
}
