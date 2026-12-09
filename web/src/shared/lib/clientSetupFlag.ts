const skipKey = (slug: string | null) => `tm-client-setup-shown:${slug ?? "-"}`;

/** El asistente se abre solo una vez por cliente y navegador; después queda en «Primeros pasos». */
export const clientSetupShown = (slug: string | null): boolean => {
  try {
    return localStorage.getItem(skipKey(slug)) === "1";
  } catch {
    return true;
  }
};

export const markClientSetupShown = (slug: string | null): void => {
  try {
    localStorage.setItem(skipKey(slug), "1");
  } catch {
    /* sin almacenamiento: se vuelve a ofrecer, no pasa nada */
  }
};
