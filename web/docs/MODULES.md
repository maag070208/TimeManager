# CheckLab — Web (mapa de módulos)

Mapa de módulos y funcionalidades del frontend web (`web/`). El producto es el
servicio de checadas (registro electrónico de jornada + RH de soporte); las
pantallas de tickets, inventario, cocina y guardia del ERP origen ya no existen.

## Stack

| Capa | Tecnología |
|------|------------|
| UI | React 19 |
| Build | Vite 6 + TypeScript 5.7 |
| Estado | Redux Toolkit 2 (`react-redux`) |
| Rutas | React Router 7 (`HashRouter`) |
| Design system | `@axzydev/axzy_ui_system` 1.8.14 |
| i18n | i18next + react-i18next (es + en) |
| Realtime | Ably 2.27 (token por usuario) |
| PDF | `@react-pdf/renderer` 4 |
| HTTP | axios (`shared/api/client`) |
| Escritorio | Electron (`pnpm desktop`) |
| Tests E2E | Playwright |

## Arquitectura

Feature-Sliced Design (FSD):

```
src/
  app/        # bootstrap, HashRouter, store, guards
  entities/   # API + modelos + slices por dominio
  features/   # casos de uso (model/use*.ts + ui/)
  widgets/    # composición compleja (PDFs, credencial)
  pages/      # rutas
  shared/     # api, ui, lib, i18n, pdf, utils
```

- Estado global Redux: `auth`, `notifications`, `toast`.
- Cada entidad: `api/*.ts` (cliente axios), `model/types.ts` (+ slice si aplica), `index.ts` (barrel).

## Multi-cliente: ruta por cliente y subdominio

Cada cliente se resuelve de la URL (`shared/lib/tenant-route`, `shared/api/tenant`):

- **Ruta por cliente (local-first)**: `http://localhost:5006/#/cliente1/home`,
  `/#/cliente2/home`. El primer segmento del hash es el slug y `HashRouter`
  arranca con `basename="/<slug>"`; la URL canónica de inicio es
  `/#/<slug>/home` y el login `/#/<slug>/login`. Un slug desconocido cae en su
  login (`/#/noexiste/login`).
- **Subdominio (legado y producción)**: `acme.localhost:5006` /
  `acme.<VITE_TENANT_BASE_DOMAIN>`. El slug sale del host y la URL sigue **sin
  prefijo** (`/#/login`, `/#/`, `/#/hr/time-clock`): los enlaces y sesiones
  existentes no cambian.
- La plataforma (ADMIN/SUPPORT) vive siempre sin prefijo (`/#/login`, `/#/`).
  `TenantRouteGate` corrige una URL que no coincide con la sesión: personal de
  plataforma bajo el prefijo de un cliente, o un cliente bajo la ruta de otro.
- Los primeros segmentos que ya son rutas de la app (`login`, `home`,
  `mi-jornada`, `teletrabajo`, `users`, `employees`, `departments`, `subareas`,
  `roles`, `plans`, `notifications`, `hr`, `time-clocks`, `schedules`) nunca se
  leen como slug y quedan reservados al dar de alta clientes.
- `/users/*` conserva el prefijo del cliente (`/#/acme/users` →
  `/#/acme/employees`).

## Roles y permisos

| Rol | Quién | Alcance |
|-----|-------|---------|
| `ADMIN` | Equipo CheckLab (super admin) | Todos los permisos, incluidos `roles.manage` y `system.configure` |
| `SUPPORT` | Equipo CheckLab (soporte) | Usuarios (ver/editar), relojes, horarios, asistencia, auditoría y planes (ver); sin expedientes ni nómina |
| `CLIENT_ADMIN` | Administrador del cliente | Todo lo operativo de su empresa; sin `roles.manage` ni `system.configure` |
| `HUMAN_RESOURCES` | RH del cliente | Expedientes, altas de personal, checadas, horarios, horas extra, nómina y reportes |
| `CLIENT_STAFF` | Personal del cliente | Solo su propia asistencia (`attendance.view: OWN`) y su jornada/teletrabajo |

Los roles viven en BD (tabla `roles`) y la UI se gobierna por permisos (`useCan`,
`RequiresPermission`); la matriz base está en
`api/prisma/seed-data/role_permissions.json`.

## Módulos

### 1. Auth
- Rutas: `/login`
- `pages/auth/LoginPage`, `features/auth/login`
- Login usuario/password por cliente (slug en la URL), token + sesión
  (`shared/api/session`), `me`, refresh y logout. `PrivateRoutes` redirige sin
  token y fuerza el cambio de contraseña provisional.
- Acceso general (`/#/login`, sin cliente): lo primero que pide es el **código de
  la empresa**. «Continuar» lo valida con `/auth/branding`: uno que no existe se
  queda en la pantalla con el aviso («no es tu usuario»); uno válido recarga en
  `/#/<código>/login`. Usuario y contraseña de plataforma quedan detrás de
  «¿Eres del equipo de CheckLab? Entra como administrador» (o `/#/login?admin=1`,
  que usan las pruebas); si ahí fallan las credenciales, avisa que el personal
  entra con el código de su empresa.
- «¿No es tu empresa? Cambiar» (login de un cliente) y «Escribir otro código»
  (cliente que no existe) recargan en el acceso general, sin subdominio de cliente.
- Personal (`/employees`): `features/tenant/staff-access` muestra a quien da de
  alta personal el enlace de acceso y el código de la empresa, con botón de copiar.

### 2. Inicio
- Rutas: `/` (entrada), `/home` (inicio explícito)
- `pages/home/HomePage` + `features/tenant/tenant-switcher` (`useClientContext`)
- Sin cliente elegido (ADMIN/SUPPORT) = consola de plataforma: clientes, estado,
  personas y relojes contra su límite, plan y alta guiada
  (`pages/home/PlatformHomePage`, `features/tenant/tenants-console`). Editar,
  entrar, relojes, agente y suspender/reactivar viven en el detalle `/tenants/:id`.
- Con cliente (o sesión de cliente) = inicio del cliente
  (`features/home/client-overview`, con esqueleto de la página mientras cargan sus bloques): tableros de personal, expedientes,
  asistencia de hoy, tiempo extra, contratos por vencer (solo si hay alguno) y huecos de configuración.
- Configuración inicial del cliente (`/settings/setup`, `pages/setup/ClientSetupPage`,
  `features/tenant/client-setup`, permiso `departments.manage`): asistente de
  departamentos, puestos (salario opcional), día en que empieza la semana de
  nómina (`nomApi.updateConfig({ weekStartDay })`), checada web con o sin comida, horarios rápidos
  (días, entrada, salida y comida; el resto se ajusta en Horarios) y alta rápida de personas como Personal con
  contraseña provisional, horario desde hoy y sus accesos para compartir (`shared/ui/access-card`). Todos los pasos son opcionales. Cada
  alta se guarda al momento, y lo que quede escrito sin pulsar «Agregar» o «Dar de alta» se guarda al salir
  del paso (Continuar, Atrás, la barra de pasos o Terminar después); una persona a medio llenar no deja
  salir y dice qué falta, y una completa se da de alta y el paso se queda para mostrar sus accesos. Si el cliente no tiene departamentos o puestos
  activos, el inicio lo abre solo la primera vez (marca por cliente y navegador
  en `shared/lib/clientSetupFlag`) y lo deja como primer paso de «Primeros pasos».
  Escenario: `tests/features/configuracion-inicial.feature`.

### 3. Mi jornada y teletrabajo (autoservicio)
- Rutas: `/mi-jornada`, `/teletrabajo`
- `pages/nom/*`, `features/nom`
- El trabajador consulta sus marcajes y jornada, reporta discrepancias y registra
  su teletrabajo (NOM/LFT 2027). Endpoints: `/nom/*`.
- `/mi-jornada` es `pages/nom/MyWorkdayPage.tsx` (arma el estado del día) más una tarjeta por
  bloque en `features/nom/worker-portal/ui`: `PunchCard` (checar), `MyPunchesCard` (marcajes y
  discrepancia), `TeleworkCard`, `OvertimeRequestsCard`, `RecordCard` (acuerdo y conformidad
  semanal), `LeaveCard` y `PendingAgreements`. Los hooks viven en `model/`; cada acción confirma
  con `usePortalToast`.
- Administración de teletrabajo (`pages/nom/TeleworkAdminPage.tsx`, RH): las tarjetas de política
  muestran solo lo guardado; el editor marca en vivo los 6 temas que exige la política (horario,
  desconexión, riesgos, equipo, lactancia, reversibilidad), no deja guardar si falta alguno y ofrece
  «Usar plantilla». «Terminar» a un teletrabajador pide confirmación, y cada checklist recibido se
  abre con sus respuestas Sí/No.

- Correcciones de checadas (RH): pantalla propia `/hr/time-clock/correcciones`
  (`pages/nom/PunchCorrectionsPage.tsx`, menú Asistencia, permiso `time_clock.write`) con
  `features/nom/punch-corrections` como tabla y pestañas Por revisar / Aprobadas / Rechazadas / Todas;
  rechazar pide motivo en un diálogo. Ya no vive en Acuerdos con el personal. En Mi jornada,
  «Me faltó checar» no ofrece comida si el cliente la apagó.

- Horario al dar de alta (asistente de inicio y Nuevo empleado): si el cliente tiene un solo horario activo
  viene elegido; el asistente conserva el último elegido entre altas. Sin horario se avisa en ámbar que no
  se marcarán retardos, faltas ni horas extra.

- Mi jornada: la tarjeta de Entrada muestra el retardo del día (`nomApi.myToday`, misma regla que Asistencias), «A tiempo», «Sin horario asignado» o «Hoy es tu descanso».

### 4. Personal (cuentas + expedientes)
- Rutas: `/employees`, `/employees/:id`, `/employees/:id/account`,
  `/employees/:id/edit`, `/employees/records`, `/employees/catalogs/documents`,
  `/employees/disciplinary-reports`, `/employees/disciplinary-reports/:id`,
  `/employees/:id/history`, `/employees/new`, `/employees/import`
- `pages/employees/*`, `features/user/*`, `features/hr/*`
- Lista (con `hr.records` sale del expediente; si no, de las cuentas), alta,
  edición de perfil (foto, datos, documentos), baja/reactivación, historial,
  importación Excel, actas administrativas y catálogo de tipos de documento.
- Alta (`/employees/new`): con `schedules.manage`, el paso de organización ofrece
  un horario activo opcional que se asigna desde hoy (`POST /schedules/assignments`);
  si falla, la persona queda dada de alta y se avisa.
- Pestaña **Actividad** de la ficha: `GET /hr/:id/overview` (`hr.records`) con
  documentos cargados/faltantes, checadas de los últimos 30 días, actas del año
  y horario vigente. Ya no depende de tickets, tareas ni inventario.
- `/users/*` redirige a su equivalente en `/employees/*`.

### 5. Departamentos y subáreas
- Rutas: `/departments`, `/departments/:id`, `/subareas`
- `pages/departments`, `pages/subareas`, `features/department`, `features/subarea`
- CRUD con baja lógica; el detalle del departamento muestra su plantilla.
- Endpoints: `/departments`, `/subareas`.

### 6. Roles y permisos
- Ruta: `/roles` (guard `roles.manage`)
- `pages/roles/RolesPage`, `features/roles/roles-console`
- Matriz rol → permiso → alcance, catálogo de permisos, políticas ABAC, acceso
  efectivo por persona, probador y bitácora de cambios. Endpoints: `/permissions/*`.
- Con cliente activo no se ofrecen roles de plataforma (ADMIN/SUPPORT).

### 7. Planes y clientes (plataforma)
- Rutas: `/plans` (guard `plans.view`) y consola de clientes en `/`
- `pages/plans/PlansPage`, `features/plan/plans-console`, `entities/plan`
- Catálogo de planes (`plans.manage`): nombre, personas, relojes y precio de
  lista; baja/reactivación. La ficha del cliente (`PlanAssignDialog`) muestra
  uso/límite y asigna plan. Endpoints: `/plans`, `/tenants`.

### 8. Notificaciones

- Campana en la barra superior (`NotificationBell`, slice `features/notification/list`): contador en vivo por Ably, últimos avisos, marcar todo leído y «Ver todas». Correcciones y vacaciones abren su pantalla.
- Ruta: `/notifications`
- `pages/notifications`, `features/notification`, `entities/notification`
- Bandeja, no leídas, marcar leída/todas, borrar y avisos en vivo por Ably
  (`useAblyNotifications`). Endpoints: `/notifications/*`, `/notifications/ably-token`.

### 9. Reloj checador (Hikvision)
- Solo existe para clientes con el canal `CLOCK` en `tenant.punchChannels`; sin
  ese canal estas rutas se ocultan del menú y redirigen a `/` (gate
  `RequiresPunchChannel`). El reporte de entradas/salidas ya no depende del
  reloj: vive en `/hr/time-clock/entries-exits` y come del flujo unificado
  web/app/reloj, así que se queda siempre visible.
- Rutas: `/hr/time-clock`, `/hr/time-clock/entries-exits`,
  `/hr/time-clock/roster`, `/hr/time-clock/employees`,
  `/hr/time-clock/employees/differences`
- Rutas de configuración: `/time-clocks`, `/time-clocks/dashboard`,
  `/time-clocks/people`, `/time-clocks/inspect`
- `pages/access/*`, `features/access/*`, `widgets/time-clock-dashboard`,
  `widgets/employee-clock`
- Checadas del reloj, reporte de entradas/salidas, roster, vínculo de números
  del reloj con personas, diferencias y administración de relojes (URL, estado,
  credenciales write-only). Endpoints: `/time-clock/*`.

### 10. Horarios, tiempo extra y pre nómina
- Rutas: `/schedules`, `/schedules/new`, `/schedules/:id/edit`,
  `/schedules/assign`, `/schedules/overtime/approval`, `/schedules/payroll`
- `pages/schedules/*`, `pages/overtime/*`, `features/schedule/*`
- Horarios y asignación masiva, aprobación de tiempo extra y pre nómina semanal.
  Endpoints: `/schedules/*`, `/overtime/*`.
- Horarios: las reglas de jornada se muestran en palabras («10 min de tolerancia
  al entrar y al salir · 1 h de comida · Horas extra desde 1 h»).
- Asignar horario: cada persona tiene «Agregar»/«Quitar»; al marcar varias aparece
  «Agregar al horario»/«Quitar del horario» al pie de la lista (sin flechas al centro).
- Pre Nómina: si la semana incluye hoy, un aviso dice cuántos días van y ofrece
  «Ver la semana pasada».

## Widgets (`widgets/`)

| Widget | Función |
|--------|---------|
| `disciplinary-report` | Preview HTML + PDF del acta administrativa |
| `employee-credential` | Credencial PNG/QR del empleado (`buildQrPayload`, DPI, cardSpec) |
| `employee-clock` | Tarjeta/chip del vínculo del empleado con el reloj |
| `reports` | PDFs de reportes (Pre Nómina, Tiempo extra, Entradas y salidas, Cierre de pre-nómina) |
| `time-clock-dashboard` | Tarjetas y estado del reloj en el dashboard |

## Entidades (capa API/modelo)

`access`, `agent`, `audit-log`, `dashboard`, `department`, `hr`, `nom`,
`notification`, `overtime`, `permission`, `plan`, `report`, `schedule`,
`subarea`, `sys-config`, `tenant`, `time-clock`, `user`.

## Convenciones

- **Versión nueva publicada:** si una pestaña abierta desde antes pide un archivo que ya no existe, se recarga sola una vez (`vite:preloadError` en `app/main.tsx` y el `ErrorBoundary`, con `shared/lib/staleBuild.ts`); si vuelve a fallar en menos de 30 s, se muestra el AX-14.
- **Configuración general:** «Archivar registros vencidos» se habilita solo con la retención guardada.
- **Puestos:** un solo formulario (`entities/payroll` → `PositionDialog`, nombre, salario diario y SBC) en Catálogos y en Nómina configurable.
- **Tic que explica una pantalla:** `shared/ui/tic-coach` (`TicCoach`, globo con texto animado); lo usan el asistente de configuración y `features/payroll/payroll-guide` (Nómina configurable, por pestaña, se puede ocultar).
- **Historial de pre-nóminas:** cada semana descarga su PDF (`@widgets/reports`, inyectado desde la página) y su Excel (CSV).
- Feature: `features/<dominio>/<caso-uso>/{model}/use*.ts, ui/*.tsx, index.ts`.
- Página: `pages/<dominio>/*Page.tsx` que compone feature(s).
- Imports por alias: `@app`, `@entities`, `@features`, `@pages`, `@widgets`, `@shared`.
- i18n namespaces por dominio en `shared/i18n/locales/{es,en}/`.
- Carga: `ITPage loading` para página completa, `ContentSkeleton` para bloques.
- PDF: diseño de la web sobre blanco, desde `shared/pdf`. `PdfLetterhead` (logo, cliente, título, subtítulo con el periodo y línea con el color del cliente), `PdfKpis` (tarjetas con franja de tono `info`/`success`/`warning`/`danger`/`neutral`), `PdfFooter` y `pdfTheme` (tabla de encabezado claro, insignias). Nada de bandas oscuras propias en cada reporte.
- Sin comentarios en código salvo casos no obvios.
- Ayuda de Tic (`features/help/help-assistant`): botón flotante en todas las
  pantallas privadas con sugerencias de la pantalla actual, recorrido guiado
  (`shared/ui/guided-tour`) y preguntas frecuentes con buscador (estas solo con
  `users.view`). El contenido está en el namespace i18n `help` (`pages` por ruta,
  `faqs`); la ruta registrada más larga gana. Los pasos del recorrido señalan
  elementos con `data-tour`: `kpis`, `tabs` y `table` vienen de los componentes
  compartidos; `assign-panes`, `agreements-topics` y `help` están puestos a mano.
  Guías de tareas (`guides`, 44 en todas las pantallas del menú; lista y estado
  en `docs/AYUDA_TIC.md`). Se muestran según los permisos de cada persona
  (`permission` de la guía) y primero las de la pantalla más cercana a la ruta: un
  paso con `click` espera el clic de la persona en lo señalado y avanza solo; los
  pasos sin `click` (escribir en un campo) avanzan con «Siguiente». Un paso señala
  por `target` (`data-tour`), `selector` CSS o `label` (texto del botón). La
  tarjeta de Tic no cuenta como clic fuera, así que no cierra el diálogo abierto.
  Cada tarjeta KPI lleva `data-tour="kpi-<id>"` y cada pestaña `tab-<id>`.
  Si una guía deja de funcionar al cambiar un botón, revisa su `label`/`selector`;
  `helpGuides.screens.test.ts` falla si un paso apunta a un texto, `name` o
  `data-tour` que ya no existe. El contenido deja espacio abajo (`!pb-24`) para
  que el botón de Tic no tape la última fila.
- `ITButton` no pasa `aria-label` al botón: usa la prop `ariaLabel`.
  No usa IA ni sale del navegador.
- Logo de CheckLab en la app y el login: `shared/ui/brand-logo` (símbolo + nombre
  escrito, siempre «CheckLab»; los SVG con wordmark dicen «Checklab»).
- Nombres capturados todo en mayúsculas se muestran con `displayName`
  (`shared/lib/displayName`); el dato guardado no cambia.

## Landing pública (`/#/landing`)

Página de marketing pública (sin sesión) con diseño **bento**, tema claro/oscuro
(toggle persistido en `localStorage:tm-landing-theme`) y capturas reales del
producto en `public/landing/*.jpg`.

- Archivos: `src/pages/landing/LandingPage.tsx` + `landing.css`; ruta pública en
  `app/App.tsx` (`/landing`, reservada en `APP_ROOT_PATHS` para que el slug del
  cliente no la capture). Enlace “Conoce CheckLab” desde el login.
- Secciones: hero, bento de producto (asistencia, personal, horarios, portal
  móvil, reloj + agente, multi-cliente, cumplimiento), galería, agente,
  formas de checar (web, app Android/iOS y reloj Hikvision; sin reloj físico
  obligatorio), FAQ y CTA. Sin planes ni precios: se cotizan con la demo.
- Menú y enlaces internos (`#producto`, `#checar`…): el router es de hash, así que
  un `href="#id"` normal se leería como ruta y caería en el login. `scrollToSection`
  intercepta esos clics en la raíz de la página y desplaza a la sección.
- Capturas: se generan con Playwright contra el stack E2E (`api/scripts/e2e-seed.ts`),
  se anonimiza la barra superior (cliente/usuario) y la consola de clientes se
  sustituye por una ilustración con clientes ficticios: la landing es pública y
  no debe revelar qué clientes existen
  iniciando sesión como `acme.admin` / `acme.staff` / `e2e.admin` y guardando en
  `public/landing/`. Para regenerarlas, repetir la captura con el runner
  `node scripts/e2e-run.mjs <spec-de-captura> --project=chromium`.
- E2E: `tests/e2e/landing.spec.ts` (tema, FAQ, formas de checar, login) y
  `tests/e2e/landing.mobile.spec.ts` (sin desbordes en móvil).
- Animación: revelado por scroll con `IntersectionObserver` (`[data-reveal]`),
  tarjetas flotantes en el hero, hover de tarjetas/capturas y aurora sutil;
  todo se desactiva con `prefers-reduced-motion`. Las capturas se recortan en
  móvil (`lp-shot`) para que se lean y la página no desborde (`overflow-x: clip`).
