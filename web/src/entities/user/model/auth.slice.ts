import {
  createAsyncThunk,
  createSlice,
  type PayloadAction,
} from "@reduxjs/toolkit";
import { authApi } from "../api/userApi";
import { rememberProvisionalPassword } from "./provisional-password";
import {
  isTotpChallenge,
  type AuthMe,
  type AuthUser,
  type LoginResponse,
} from "../model/types";
import i18n from "@shared/i18n";
import { setSelectedTenant } from "@shared/api/tenant";
import { errorMessage } from "@shared/api/errors";

/** Paso de 2FA pendiente: se completa con `POST /auth/totp/*` (token de 5 min). */
export interface TotpPending {
  stage: "enroll" | "verify";
  token: string;
}

interface State {
  token: string | null;
  refreshToken: string | null;
  user: AuthUser | null;
  loading: boolean;
  error: string | null;
  /** Reto de 2FA pendiente; sin él, el login sigue su curso normal. */
  totp: TotpPending | null;
}

const STORAGE_KEY = "tm_auth_v1";

const loadInitial = (): State => {
  if (typeof window === "undefined") return defaultState();
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return defaultState();
    // El reto es de 5 minutos: tras recargar se vuelve a pedir el login.
    return { ...defaultState(), ...(JSON.parse(raw) as State), totp: null };
  } catch {
    return defaultState();
  }
};

const defaultState = (): State => ({
  token: null,
  refreshToken: null,
  user: null,
  loading: false,
  error: null,
  totp: null,
});

const persist = (state: State) => {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch {
    /* noop */
  }
};

export const loginThunk = createAsyncThunk(
  "auth/login",
  async (
    creds: { username: string; password: string; tenant?: string | null },
    { rejectWithValue }
  ) => {
    try {
      const data = await authApi.login(creds.username, creds.password, creds.tenant);
      rememberProvisionalPassword(
        !isTotpChallenge(data) && data.user.mustChangePassword ? creds.password : null
      );
      return data;
    } catch (e: any) {
      // Reenviamos la causa serializable para que el componente de login
      // pueda distinguir ACCOUNT_DEACTIVATED vs INVALID_CREDENTIALS.
      return rejectWithValue({
        code: e?.code,
        message: errorMessage(e),
        details: e?.details,
        status: e?.status,
      });
    }
  }
);

export const meThunk = createAsyncThunk("auth/me", async () => {
  return authApi.me();
});

const slice = createSlice({
  name: "auth",
  initialState: loadInitial(),
  reducers: {
    logout(state) {
      rememberProvisionalPassword(null);
      setSelectedTenant(null);
      state.token = null;
      state.refreshToken = null;
      state.user = null;
      state.error = null;
      state.totp = null;
      persist(state);
    },
    /** Actualiza los tokens (p. ej. tras un refresh) sin tocar al usuario. */
    setTokens(state, action: PayloadAction<{ token: string; refreshToken?: string }>) {
      state.token = action.payload.token;
      if (action.payload.refreshToken) state.refreshToken = action.payload.refreshToken;
      persist(state);
    },
    /**
     * Marca la sesión como autenticada solo con la `LoginResponse` final (tras
     * confirmar el alta o verificar el código). El reto pendiente se limpia.
     */
    sessionEstablished(state, action: PayloadAction<LoginResponse>) {
      setSelectedTenant(null);
      state.token = action.payload.token;
      state.refreshToken = action.payload.refreshToken ?? null;
      state.user = action.payload.user;
      state.loading = false;
      state.error = null;
      state.totp = null;
      persist(state);
    },
    /** Vuelve al formulario de credenciales desde el reto de 2FA. */
    clearTotp(state) {
      state.totp = null;
    },
  },
  extraReducers: (builder) => {
    builder
      .addCase(loginThunk.pending, (state) => {
        state.loading = true;
        state.error = null;
      })
      .addCase(loginThunk.fulfilled, (state, action) => {
        state.loading = false;
        if (isTotpChallenge(action.payload)) {
          // Todavía no hay sesión: la cuenta de plataforma debe completar el 2FA.
          state.totp = {
            stage: action.payload.totpRequired,
            token:
              action.payload.totpRequired === "enroll"
                ? action.payload.enrollmentToken
                : action.payload.challengeToken,
          };
          state.token = null;
          state.refreshToken = null;
          state.user = null;
          persist(state);
          return;
        }
        setSelectedTenant(null);
        state.token = action.payload.token;
        state.refreshToken = action.payload.refreshToken ?? null;
        state.user = action.payload.user;
        state.totp = null;
        persist(state);
      })
      .addCase(loginThunk.rejected, (state, action) => {
        state.loading = false;
        state.error = action.error.message ?? i18n.t("auth:login.errorAuth");
      })
      .addCase(meThunk.fulfilled, (state, action: PayloadAction<AuthMe>) => {
        state.user = action.payload;
        persist(state);
      });
  },
});

export const { logout, setTokens, sessionEstablished, clearTotp } = slice.actions;
export default slice.reducer;
