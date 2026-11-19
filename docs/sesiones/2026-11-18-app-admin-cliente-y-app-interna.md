# Sesión 2026-11-18 — App del admin del cliente y app interna (CheckLab Admin)

Resumen de la sesión «revisa el plan y termínalo» sobre
`glistening-moseying-fox.md`. El objetivo era doble: **llevar la app móvil a paridad con la web para
el administrador del cliente** y **compilar una segunda app, separada, para el equipo de CheckLab**,
para que un cliente no pueda ni intentar entrar como administrador. Todo vive en el árbol de trabajo
de `main` (los commits se hacen al final de la sesión).

## 1. Dos apps desde el mismo código (paso 1)

- `core/AppVariant.kt` (`CLIENT` / `PLATFORM`) viaja a Koin (`initKoin(..., variant)`) y a
  `SessionRepository`: la app de clientes exige código de empresa; la interna entra sin empresa y
  manda `X-App-Variant: platform` en el login.
- `SessionRepository`: cada app solo acepta a los suyos (`PLATFORM_USES_WEB` / `CLIENT_NOT_ALLOWED`),
  guarda nombre de empresa, y el login de cliente persiste la empresa recordada (el login abre directo
  en usuario/contraseña con «Cambiar»).
- `LoginViewModel`/`LoginScreen` por variante: la interna no pide empresa y muestra «Consola del
  equipo».
- **Android**: flavors `client` (`com.axzydev.checklab`, ícono navy) y `platform`
  (`com.axzydev.checklab.admin`, ícono esmeralda generado con `scripts/gen-platform-icons.py`), con
  `BuildConfig.APP_VARIANT` y `resValue` del nombre. APKs verificados con `aapt2` (ids y labels).
- **iOS**: target `iosAppAdmin` en el mismo `.xcodeproj` (fuentes y framework `Shared` compartidos,
  `ConfigAdmin.xcconfig`, `AppIconAdmin` normal/dark/tinted, esquemas **compartidos** en
  `xcshareddata`); `MainViewController` lee `CHECKLAB_APP_VARIANT` del `Info.plist`. Los dos targets
  compilan en simulador (ver §4). Bug de Kotlin/Native encontrado y corregido: un `const val NAME_MAX`
  exportado chocaba con la macro de `<limits.h>` y rompía `Shared.h` al compilar Swift.
- **Candado en el API**: el login sin empresa se rechaza (`403 PLATFORM_LOGIN_WEB_ONLY`) cuando
  `X-Client-Version` es `app/…` y no viene `X-App-Variant: platform`; la web y las herramientas
  internas siguen entrando. Está en `api/src/modules/auth/services/platform-access.ts`, con prueba
  unitaria y de integración. El header no es un secreto: la barrera real son las credenciales del
  equipo (y el 2FA TOTP propuesto, aún pendiente).
- **CI**: Android compila las dos variantes; iOS corre pruebas y `xcodebuild` de los dos esquemas.
  `scripts/version.mjs` mantiene una sola versión también en `ConfigAdmin.xcconfig`.

## 2. Consola de plataforma en la app interna (paso 2)

Paquete `platform/`: `TenantsApi` (lista/ficha/alta/estado/plan/canales/pagos/impersonate),
`PlansApi` (CRUD), reglas de permisos (`tenants.*`, `plans.*`) y validaciones espejo del API.
Pantallas `PlatformHome`, `ClientsContent`, `PlansContent` y `OperateClientContent`.

- `core/tenancy/TenantContext`: cliente operado en el almacén cifrado; `HttpClientFactory` manda
  `X-Tenant-Id` en cada petición cuando hay cliente elegido.
- «Entrar como cliente» llama primero a `POST /tenants/:id/impersonate` (auditoría) y solo entonces
  guarda la elección. El menú del cliente aparece completo y la barra fija dice «Operando X · Salir».
- El módulo Koin de plataforma solo se registra en la variante `PLATFORM`.

## 3. Paridad del administrador del cliente (bloques A–G)

| Bloque | Qué quedó |
|---|---|
| A. Asistencias | `clocks/Attendance*`: periodo (día/semana/quincena/mes) con validación, 7 vistas, búsqueda/departamento/bajas, rejilla por persona con entrada/comida/regreso/salida, detalle del día con sesiones, resumen tocable y export CSV + resumen compartido (`core/share`, `expect/actual` Android/iOS; PDF nativo pendiente) |
| B. Personal | `people/`: lista con filtros/KPIs, alta y edición completas, cuenta (rol/contraseña/baja/reactivación/borrado), importación por pegado con la plantilla web, historial con excepciones por persona, ficha con Actividad/Documentos/Reloj/Datos, historial de checadas con mapa externo, descuentos, foto y tablero de expedientes |
| C. Acuerdos y correcciones | `settings/WorkdayAgreements*` + `PunchCorrectionsScreen`: jornada acordada, forma de registro con firma patronal, correcciones de checadas (aprobar/rechazar con historial) y aviso de privacidad (ver/publicar/quién falta) |
| D. Organización y catálogos | `people/DepartmentsScreen` y `ActasScreen` (alta/edición/baja, subáreas, actas con compartir) + paquete `catalogs/` (documentos, permisos, puestos, sangre, géneros…) |
| E. Relojes | `clocks/TimeClockAdmin*`: dashboard, alta/edición/baja y API key, importación por rango, personas y tarjetas, vinculación con sugerencias, padrón con bajas por motivo e inspección de solo lectura |
| F. Nómina y configuración | `payroll/`: pre-nómina con snapshot, cierre/reapertura e historial, configuración de nómina y asignación de puestos; `approvals/`: tiempo extra por periodo con rechazo motivado y constancia semanal LFT; `settings/`: configuración por tabs, teletrabajo NOM-037, roles y auditoría |
| G. Inicio | `home/`: KPIs, asistencia de hoy con «quién falta» (lleva a Asistencias), pendientes con acción, accesos rápidos por permiso y fechas próximas |

La consola de plataforma y los bloques comparten el mismo código base y el mismo API: no hay lógica
de negocio duplicada en la app.

## 4. Verificación

- **Pruebas KMP**: `./gradlew :shared:testAndroidHostTest` → **394 pruebas, 0 fallas**; iOS
  (`:shared:iosSimulatorArm64Test`) y `compileKotlinIosSimulatorArm64` en verde.
- **Android**: `:androidApp:assembleClientDebug` y `:androidApp:assemblePlatformDebug` → APKs debug;
  paquetes `com.axzydev.checklab` / `com.axzydev.checklab.admin`, etiquetas «CheckLab» / «CheckLab
  Admin».
- **iOS**: `xcodebuild -scheme iosApp` y `-scheme iosAppAdmin` (simulador) → **BUILD SUCCEEDED** los
  dos, con `CHECKLAB_APP_VARIANT=client` / `platform` y bundle ids distintos; conviven en el mismo
  iPhone.
- **API**: unitarias 191/191 y `typecheck` limpio; suite de integración de auth 16/16 (incluye el
  candado del login de plataforma).

## 5. Pendientes honestos

- PDF nativo del reporte de Asistencias (hoy CSV + resumen compartido).
- Selector de archivos nativo: importar `.xlsx` y subir foto/documentos del expediente.
- Consola: alta de cargos, branding y módulos por cliente; editar datos del cliente.
- Relojes: biometría (huellas) y alta/baja de personas del sistema en el reloj.
- Filtro de Asistencias por estado al venir del inicio.
- 2FA (TOTP) obligatorio para ADMIN/SUPPORT de plataforma (propuesto en el plan, no implementado).
- Sigue fuera de alcance: mapa nativo, push FCM/APNs, inglés y screenshot tests.

## 6. Lecciones

- **Kotlin/Native**: cualquier `const val` exportado a Objective-C puede chocar con una macro de C y
  romper el compilado Swift (`NAME_MAX` de `<limits.h>`); nombrar `MAX_*_LENGTH` o marcar
  `@HiddenFromObjC`.
- **Gradle en paralelo**: varios agentes compilando el mismo módulo corrompen las cachés
  incrementales de Kotlin (`Storage ... already registered`) y hacen que la suite tarde 15-45 min;
  la verificación final debe correrse sin otros builds en vuelo.
- Los tests de ViewModel que usan `viewModelScope`/`Dispatchers.Main` necesitan `setMain` y esperar
  las recargas; si no, se cuelgan y aparecen como `TimeoutCancellationException`.
