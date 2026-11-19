# CheckLab — app móvil (Kotlin Multiplatform)

App Android/iOS con Compose Multiplatform que consume el mismo API que la web. Plan por fases:
[docs/PLAN_PARIDAD_WEB_APP.md](docs/PLAN_PARIDAD_WEB_APP.md).

**Decisión de producto:** hay **dos apps desde el mismo código** y se instalan por separado:

| App | Variante | Quién la usa | Android | iOS |
|---|---|---|---|---|
| **CheckLab** | `CLIENT` | personal, RH y administradores de la empresa cliente | `com.axzydev.checklab` | `checklab` |
| **CheckLab Admin** | `PLATFORM` | equipo de CheckLab (ADMIN/SUPPORT): consola de clientes y planes, y "operar cliente" | `com.axzydev.checklab.admin` | `checklab-admin` |

La app de clientes no ofrece (ni deja) entrar con una cuenta de plataforma, y la interna rechaza
cuentas de cliente. La web sigue siendo la consola de plataforma completa; la app interna comparte
el menú y los servicios del cliente cuando el equipo entra a operar uno.

## Dos apps, mismo código (`core/AppVariant.kt`)

- La variante viaja a Koin (`initKoin(apiUrl, platform, variant)`) y a `SessionRepository`: la app
  de clientes exige **código de empresa**; la interna entra **sin empresa** y manda
  `X-App-Variant: platform` al hacer login.
- Android: flavors `client` y `platform` del módulo `androidApp` (build config `APP_VARIANT`,
  `resValue` del nombre e ícono esmeralda propio en `androidApp/src/platform/res/`, generado con
  `scripts/gen-platform-icons.py`).
- iOS: dos targets en `iosApp/iosApp.xcodeproj` (`iosApp` con `Config.xcconfig`, `iosAppAdmin` con
  `ConfigAdmin.xcconfig`) que comparten las fuentes Swift y el framework `Shared`; el target lee
  `CHECKLAB_APP_VARIANT` del `Info.plist`.
- Candado en el API: el login sin empresa (plataforma) se rechaza (`403 PLATFORM_LOGIN_WEB_ONLY`)
  cuando la petición viene de la app de clientes; solo la app interna, la web y las herramientas
  internas pueden pedirlo (`api/src/modules/auth/services/platform-access.ts`).

```bash
# Android: las dos apps (APK debug)
./gradlew :androidApp:assembleClientDebug :androidApp:assemblePlatformDebug
# iOS: las dos apps en simulador
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug \
  -destination 'generic/platform=iOS Simulator' build
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosAppAdmin -configuration Debug \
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
| `clocks/` | Relojes (dashboard, alta/edición/baja, importación por rango, personas y tarjetas, vinculación con sugerencias, padrón e inspección de solo lectura) y Asistencias del admin (periodo día/semana/quincena/mes, 7 vistas, filtros, rejilla por persona con entrada/comida/regreso/salida, detalle del día con sesiones, export CSV y resumen compartido) |
| `settings/` | Acuerdos de jornada (los 4 temas: jornada, forma de registro con firma patronal, correcciones de checadas con aprobación/rechazo e historial, aviso de privacidad), configuración del sistema, teletrabajo NOM-037, roles y auditoría |
| `platform/` | **Solo app interna**: consola de plataforma (clientes con alta/ficha/estado/plan/canales/pagos, planes con alta/edición/baja, operar cliente con auditoría y banner "Operando X · Salir") |
| `auth/` | Login (dos apps: con código de empresa o sin él), cambio de contraseña y Mi perfil con la credencial y su QR (mismo JSON v2 que la web, librería [qrose](https://github.com/alexzhirkevich/qrose)) |

Pantalla de arranque navy nativa en Android (`Theme.CheckLab`) e iOS (`UILaunchScreen` +
`LaunchBackground`), seguida del splash de Compose.

CI: los jobs `app-android` (pruebas + APK debug de las dos variantes) y `app-ios` (pruebas +
`xcodebuild` de los dos targets) de `.github/workflows/ci.yml`.

Pendiente: mapa nativo (hoy abre el mapa externo), push FCM/APNs, selector de archivos nativo
(importar `.xlsx` y subir foto/documentos del expediente), PDF nativo del reporte de Asistencias
(hoy se comparte CSV y resumen en texto), alta de cargos y branding/módulos por cliente en la
consola, filtro de Asistencias por estado desde el inicio, Lottie en el splash, traducción al inglés
y screenshot tests. Biometría (huellas) y alta/baja de personas del sistema en el reloj también quedan pendientes. Ver la tabla de estado en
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
- **Blobatar para KMP** (`design/blobatar/`): port del núcleo de [blobatar](https://github.com/Alain00/blobatar)
  2.7.0 (MIT). Mismo nombre → misma figura que en la web; `BlobatarParityTest` compara contra SVG
  generados con la librería JS. `BlobatarImage(name)` la dibuja en un Canvas, sin imágenes.

## Correr contra el API local

El API demo corre en el puerto 4021 (`.claude/launch.json`, `api-demo`).

- **Android emulador**: `./gradlew :androidApp:assembleClientDebug` (usa `http://10.0.2.2:4021/api/v1`).
  La app interna es `:androidApp:assemblePlatformDebug`. Teléfono físico:
  `-Pchecklab.apiUrl=http://<host-de-la-mac>.local:4021/api/v1`.
- **iOS simulador**: Xcode con `iosApp` (clientes) o `iosAppAdmin` (interna); `Config.xcconfig` y
  `ConfigAdmin.xcconfig` apuntan a `localhost`.
- **iPhone físico**: la URL va en `CHECKLAB_API_URL` (xcconfig o línea de comandos):

```bash
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug \
  -destination "id=<UDID>" -derivedDataPath build/ios-device -allowProvisioningUpdates \
  DEVELOPMENT_TEAM=<team> "CHECKLAB_API_URL=http://<host-de-la-mac>.local:4021/api/v1" build
xcrun devicectl device install app --device <UDID> build/ios-device/Build/Products/Debug-iphoneos/checklab.app
```

Con `-scheme iosAppAdmin` se compila la app interna (mismo comando de instalación; el producto es
`CheckLab Admin.app`). Las dos tienen bundle id distinto y conviven en el iPhone; la cuenta gratuita
de firma permite 3 apps, así que puede hacer falta liberar un lugar.

Release Android exige `-Pchecklab.releaseApiUrl=...` (el dominio de producción sigue pendiente).

## Pruebas

- `./gradlew :shared:testAndroidHostTest` y `./gradlew :shared:iosSimulatorArm64Test`
  (sesión por variante, refresh, guard, permisos, zona horaria; `MockEngine`, sin red).

### Running the apps

Use the run configurations provided by the run widget in your IDE's toolbar. You can also use these commands and
options:

- Android app: `./gradlew :androidApp:assembleClientDebug` (interna: `:androidApp:assemblePlatformDebug`)
- iOS app: open the [/iosApp](./iosApp) directory in Xcode and run it from there.

### Running tests

Use the run button in your IDE's editor gutter, or run tests using Gradle tasks:

- Android tests: `./gradlew :shared:testAndroidHostTest`
- iOS tests: `./gradlew :shared:iosSimulatorArm64Test`

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html)…
## Plan de producto

- [Paridad Web → App KMP](docs/PLAN_PARIDAD_WEB_APP.md)
