/** Mes de una semana: el de su último día («26 nov – 2 dic» cae en diciembre). `YYYY-MM`. */
export const monthKeyOf = (weekStart: string): string => {
  const end = new Date(`${weekStart}T12:00:00Z`);
  end.setUTCDate(end.getUTCDate() + 6);
  return end.toISOString().slice(0, 7);
};

/** Semanas agrupadas por mes, de la más reciente a la más vieja, sin importar cómo llegaron. */
export const groupWeeksByMonth = <T extends { weekStart: string }>(rows: readonly T[]): Array<{ key: string; rows: T[] }> => {
  const groups: Array<{ key: string; rows: T[] }> = [];
  for (const row of [...rows].sort((a, b) => b.weekStart.localeCompare(a.weekStart))) {
    const key = monthKeyOf(row.weekStart);
    const last = groups[groups.length - 1];
    if (last?.key === key) last.rows.push(row);
    else groups.push({ key, rows: [row] });
  }
  return groups;
};
