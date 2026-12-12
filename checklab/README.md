# CheckLab — app móvil (Kotlin Multiplatform)

App Android/iOS con Compose Multiplatform que consume el mismo API que la web. Plan por fases:
[docs/PLAN_PARIDAD_WEB_APP.md](docs/PLAN_PARIDAD_WEB_APP.md).

**Decisión de producto:** una sola app, **CheckLab**, para las empresas cliente (personal, RH y
administradores), en Android (`com.axzydev.checklab`) e iOS (`com.axzydev.checklab`, target
`iosApp`). Siempre se entra con el **código de empresa**. Una cuenta del equipo CheckLab
(ADMIN/SUPPORT) o una que pida 2FA no entra a la app: el equipo usa la web.

**Por ahora la app es solo del empleado** (`CLIENT_APP_EMPLOYEE_ONLY` en `navigation/Menu.kt`):
cualquier rol del cliente entra directo a checar y solo ve Inicio, Mi jornada, Notificaciones y Mi
perfil; la administración se hace en la web. Las pantallas de RH siguen en el código y vuelven a
salir por permisos con `false`.

```bash
./gradlew :androidApp:assembleDebug
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug \
  -destination 'generic/platform=iOS Simulator' build
```

## Estado: Fases 0–7 en la app · Fase 8 (endurecimiento) parcial

Todas las secciones del menú del cliente ya tienen pantalla; el drawer muestra solo lo que el rol
permite (mismos permisos que la web) y cada ruta vuelve a validar el permiso.

| Paquete (`shared/commonMain`) | Pantallas |
|---|---|
| `nom/` | Mi checada (GPS puntual, cola offline cifrada con `clientEventId`, aviso de privacidad del cliente por aceptar), mis marcajes, discrepancias y corrección de una checada; Mi jornada: teletrabajo, constancia y horas extra, vacaciones y permisos |
| `approvals/` | Notificaciones, tiempo extra por periodo (día/semana/quincena/mes) con filtros, aprobación/rechazo con motivo y constancia semanal LFT, decisión de vacaciones y permisos |
| `home/` | Inicio del admin: KPIs, asistencia de hoy con "quién falta", pendientes con acción, accesos rápidos y fechas próximas (paridad con `features/home/client-overview`) |
| `catalogs/` | Catálogos del cliente (`/settings/catalogs`): documentos, permisos, puestos, tipos de sangre, géneros y el resto de catálogos con alta/edición |
| `people/` | Personal completo (búsqueda/filtros/KPIs, alta y edición, cuenta con rol/contraseña/baja/reactivación, importación por pegado, historial con excepciones por persona) y ficha con pestañas Actividad/Documentos/Reloj/Datos, historial de checadas con mapa externo, descuentos, foto y tablero de expedientes; departamentos y actas administrativas |
| `schedules/` | Horarios (editor semanal) y asignación |
| `payroll/` | Pre-nómina semanal por departamento con snapshot, cierre/reapertura, historial de cierres, puestos de nómina, configuración de nómina y asignación de personal (CSV/resumen compartido en vez de PDF) |
| `clocks/` | Relojes (dashboard, alta/edición/baja, importación por rango, personas y tarjetas, vinculación con sugerencias, padrón, inspección de solo lectura y **huellas por persona** con la estación) y Asistencias del admin (periodo día/semana/quincena/mes, 7 vistas, filtros, rejilla por persona con entrada/comida/regreso/salida, detalle del día con sesiones, filtro desde el inicio, export CSV, **PDF del periodo** y resumen compartido) |
| `settings/` | Acuerdos de jornada (los 4 temas: jornada, forma de registro con firma patronal, correcciones de checadas con aprobación/rechazo e historial, aviso de privacidad), configuración del sistema, teletrabajo NOM-037, roles y auditoría |
| `auth/` | Login con código de empresa, cambio de contraseña y Mi perfil con la credencial y su QR (mismo JSON v2 que la web, librería [qrose](https://github.com/alexzhirkevich/qrose)) |
| `core/files`, `core/pdf`, `core/share` | Selector de archivos/fotos nativo (Android `OpenDocument`, iOS `UIDocumentPicker`/`PHPicker`), generación de PDF del reporte de Asistencias (Android `PdfDocument`, iOS UIKit) y compartir archivos (FileProvider / `UIActivityViewController`) además de texto |

Pantalla de arranque navy nativa en Android (`Theme.CheckLab`) e iOS (`UILaunchScreen` +
`LaunchBackground`), seguida del splash de Compose.

Pendiente: mapa nativo (hoy abre el mapa externo), push FCM/APNs, Lottie en el splash, traducción
al inglés y screenshot tests. De la ronda de cierre de pendientes quedan detalles menores: subir el
logo del cliente desde la consola (no hay endpoint de subida; hoy solo lectura), cámara directa para
la foto del empleado (se elige de galería/archivos), editar monto/cancelar cargos y fecha de pago
(la consola registra, marca pagado al momento y edita notas), abrir el PDF de Asistencias en un
visor real (no verificable sin dispositivo), `.xls` antiguo en la importación (solo `.xlsx`) y
borrado de huellas individuales (el API solo captura/aplica/consulta). Ver la tabla de estado en
[docs/PLAN_PARIDAD_WEB_APP.md](docs/PLAN_PARIDAD_WEB_APP.md).

### Fase 0

- `shared/commonMain`: `core/network` (Ktor, JSON, token Bearer y refresh con un reintento tras 401),
  `core/storage` (`SecureStore`), `auth` (login en dos pasos por código de empresa, sesión, contraseña
  provisional, guard `destinationFor`), `home` (widgets `/dashboard/*` según permiso), `design` (tema de
  marca y componentes base), `navigation` y `di` (Koin).
- `androidMain`: Keystore (AES-GCM). `iosMain`: Keychain.
- Iconos oficiales de `brand/CheckLab-brand-package` en Android (adaptativo) e iOS (`AppIcon`).
- Login con el diseño de la web (panel navy, hoja blanca, campos píldora) e iconos Lucide nativos
  (`design/LucideIcons.kt`, generado con `node checklab/scripts/gen-lucide.mjs`).
- **Blobatar para KMP**: librería propia en el módulo `:blobatar` (`com.axzydev.blobatar`, ver
  [blobatar/README.md](blobatar/README.md)), port de [blobatar](https://github.com/Alain00/blobatar)
  2.7.0 (MIT). Mismo nombre → misma figura que en la web; `BlobatarParityTest` compara contra SVG
  generados con la librería JS. El login la usa en el panel «Tu equipo en tiempo real».

## Correr contra el API local

El API demo corre en el puerto 4021 (`.claude/launch.json`, `api-demo`).

- **Android emulador**: `./gradlew :androidApp:assembleDebug` (usa `http://10.0.2.2:4021/api/v1`).
  Teléfono físico:
  `-Pchecklab.apiUrl=http://<host-de-la-mac>.local:4021/api/v1`.
- **iOS**: Xcode con el target `iosApp`; la URL del API está en `CHECKLAB_API_URL` de
  `Config.xcconfig` (para el simulador local: `http:/$()/localhost:4021/api/v1`).
- **iPhone físico**: la URL va en `CHECKLAB_API_URL` (xcconfig o línea de comandos):

```bash
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug \
  -destination "id=<UDID>" -derivedDataPath build/ios-device -allowProvisioningUpdates \
  DEVELOPMENT_TEAM=<team> "CHECKLAB_API_URL=http://<host-de-la-mac>.local:4021/api/v1" build
xcrun devicectl device install app --device <UDID> build/ios-device/Build/Products/Debug-iphoneos/checklab.app
```

Release Android exige `-Pchecklab.releaseApiUrl=...` (el dominio de producción sigue pendiente).

## Pruebas

- `./gradlew :shared:testAndroidHostTest` y `./gradlew :shared:iosSimulatorArm64Test`
  (sesión, refresh, guard, permisos, zona horaria; `MockEngine`, sin red).

### Running the apps

Use the run configurations provided by the run widget in your IDE's toolbar. You can also use these commands and
options:

- Android app: `./gradlew :androidApp:assembleDebug`
- iOS app: open the [/iosApp](./iosApp) directory in Xcode and run it from there.

### Running tests

Use the run button in your IDE's editor gutter, or run tests using Gradle tasks:

- Android tests: `./gradlew :shared:testAndroidHostTest`
- iOS tests: `./gradlew :shared:iosSimulatorArm64Test`

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html)…
## Plan de producto

- [Paridad Web → App KMP](docs/PLAN_PARIDAD_WEB_APP.md)
