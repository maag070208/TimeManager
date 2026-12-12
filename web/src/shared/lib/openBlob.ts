/** Abre un archivo que llega como blob autenticado (no hay URL pública) en otra pestaña. */
export const openBlob = async (load: () => Promise<Blob>): Promise<void> => {
  const url = URL.createObjectURL(await load());
  window.open(url, "_blank", "noopener");
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
};
