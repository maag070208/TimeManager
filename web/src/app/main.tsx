import { ITI18nProvider, ITThemePalette, ITThemeProvider } from "@axzydev/axzy_ui_system";
import "@shared/i18n/config";
import { store } from "@app/store";
import ToastProvider from "@app/toast/ToastProvider";
import React from "react";
import { createRoot } from "react-dom/client";
import { Provider } from "react-redux";
import App from "./App";
import TenantHashRouter from "./TenantHashRouter";
import { ErrorBoundary } from "@shared/ui/error-boundary";
import "@app/index.css";
import { reloadForNewBuild } from "@shared/lib/staleBuild";

window.addEventListener("vite:preloadError", (event) => {
  if (reloadForNewBuild()) event.preventDefault();
});

if (!localStorage.getItem("it-theme-dark-mode")) {
  localStorage.setItem("it-theme-dark-mode", "light");
}

/** Paleta de marca CheckLab (CheckLab brand package). Espejo en `--tm-*` de index.css. */
const customTheme: ITThemePalette = {
  primary: "#1D2636",
  secondary: "#4A5568",
  ternary: "#F4F6FA",
  alert: "#F59E0B",
  warning: "#F2A93B",
  danger: "#BA1A1A",
  info: "#2F6FDB",
  success: "#0E9F6E",
  layout: {
    sidebarBg: "#ffffff",
    sidebarText: "#1D2636",
    navbarBg: "#1D2636",
    navbarText: "#F4F6FA",
  },
  table: {
    headerBg: "#EEF0F5",
    headerText: "#1D2636",
    rowBg: "#ffffff",
    rowText: "#1D2636",
    rowHover: "#1D2636",
  },
};

/** Textos del UI system que la app corrige mientras no llegan en una versión publicada. */
const uiSystemMessages = {
  es: { "dropfile.upload": "Cargar archivo", "dropfile.status.uploading": "Cargando...", "dropfile.status.uploaded": "Cargado" },
};

createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <Provider store={store}>
      <ITThemeProvider theme={customTheme} showFab={false} density={0.80} appearance="bento">
        <ITI18nProvider messages={uiSystemMessages}>
          <ToastProvider>
            <ErrorBoundary>
              <TenantHashRouter>
                <App />
              </TenantHashRouter>
            </ErrorBoundary>
          </ToastProvider>
        </ITI18nProvider>
      </ITThemeProvider>
    </Provider>
  </React.StrictMode>
);