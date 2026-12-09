/**
 * Contraseña provisional con la que se acaba de entrar, para no pedirla otra vez
 * en el cambio obligatorio. Vive solo en memoria (nunca en localStorage): una
 * recarga la borra y el cambio vuelve a pedir la contraseña actual. Se olvida
 * al guardar la nueva o al cerrar sesión.
 */
let provisional: string | null = null;

export const rememberProvisionalPassword = (password: string | null) => {
  provisional = password;
};

export const provisionalPassword = (): string | null => provisional;

export const forgetProvisionalPassword = () => {
  provisional = null;
};
