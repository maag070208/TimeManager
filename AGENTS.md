# AGENTS.md — TimeManager

Contexto para agentes que trabajen en este repo. Producto: sistema de RH y registro de checadas (API + web), pensado como módulo independiente con cumplimiento NOM-037 / registro electrónico de jornada (ver `docs/RH_MODULO_STANDALONE.md`).

## Estructura del repo

```
api/   Backend Express + TypeScript + Prisma (PostgreSQL)
web/   Frontend React 19 + Vite 6 + Redux Toolkit + React Router 7 (FSD)
docs/  Documentación del producto (índice en docs/README.md)
```

La documentación vive en `docs/` y se mantiene junto con el código: `docs/modules/<modulo>.md` es la ficha de cada módulo de `api/src/modules/` (alcance, endpoints, modelos, permisos, notas multi-tenant); si un módulo cambia, su ficha se actualiza en el mismo cambio. `docs/SAAS_PLAN.md` es el plan de escalamiento a SaaS multi-cliente; decisiones pendientes marcadas **[ABIERTA]**.

Monorepo con **pnpm workspaces**: `package.json` y `pnpm-workspace.yaml` en la raíz, paquetes `api` (`timemanager-api`) y `web` (`timemanager-web`), **un solo `pnpm-lock.yaml`**. `pnpm install` siempre desde la raíz. Una sola versión para API, web y app (`pnpm version:set X.Y.Z`, ver `docs/VERSIONES.md`). Scripts raíz: `pnpm dev` (ambos), `pnpm dev:api`, `pnpm dev:web`, `pnpm typecheck`, `pnpm lint`, `pnpm build`, `pnpm prisma:generate`, `pnpm prisma:migrate`, `pnpm seed`. Los Dockerfiles se construyen desde la raíz: `docker build -f api/Dockerfile .`.

## API (`api/`)

- **Stack**: Express 4, Prisma 5 con `relationJoins` (relaciones en una sola consulta con JOIN) (`prisma/schema.prisma`, 37 modelos, baseline `20261104000000_baseline_rh`), zod, JWT, Winston, Swagger, Ably, AWS S3, xlsx.
- **Estructura**: `src/core` (config, db, middlewares, permissions, policies, services, utils) y `src/modules/<modulo>/{controllers,routes,services,models,index.ts}`. Router central: `src/modules/api.router.ts`.
- **Alias TS**: `@src/*`, `@core/*`, `@modules/*` (baseUrl `./`; compilar con `tsc && tsc-alias`).
- **Módulos (18)**: `time-clock`, `access`, `hr`, `schedules`, `overtime` (núcleo RH), `auth`, `users`, `departments`, `permissions`, `audit`, `notifications`, `dashboard`, `config`, `email` (soporte), `tenants` (clientes), `plans` (catálogo de planes), `agent` (agentes on-prem) y `nom` (registro de jornada, ajustes, teletrabajo y export STPS).
- **Ficha de cada módulo**: `docs/modules/<modulo>.md`.
- **Comandos**:
  - Dev: `pnpm dev` (nodemon)
  - Build: `pnpm build` · Lint: `pnpm lint`
  - Prisma: `pnpm prisma:generate`, `pnpm prisma:migrate` (deploy), `pnpm seed`
  - Tests unitarios: `pnpm test:unit` (node:test + ts-node, `src/**/*.test.ts`, sin BD)
  - Tests de integración de flujos: `pnpm db:test:up` (Postgres 16 local en Docker, puerto 55433) y `pnpm test:integration` (API real; el arnés rechaza cualquier BD que no sea local `tm_test*`)
  - Bots de QA (flujos completos con admin, RH y 6 empleados contra un API local): `pnpm qa:bots` con el API `api-qa` de `.claude/launch.json` y la base local `tm_qa` (ver `api/qa/README.md`)
  - Personas de prueba y simulador de semana: fichas en `bots/` (quién es cada bot y qué flujos recorre); `pnpm --filter timemanager-api qa:simular -- --tenant=<slug> --weeks=2` llena de entradas y salidas la semana de un cliente en la base de `api/.env`
  - Aislamiento entre clientes: `TENANCY_CHECK_DATABASE_URL=<BD de prueba> pnpm tenancy-check` (nunca contra la nube)
  - **2FA TOTP obligatorio del equipo de plataforma** (ADMIN/SUPPORT): `TOTP_ENFORCED` lo enciende/apaga; en `NODE_ENV=test` viene apagado salvo `TOTP_ENFORCED=1`. Para bots/QA locales usar `TOTP_ENFORCED=0`. Detalle en `docs/modules/auth.md`

### Reglas de base de datos

- PostgreSQL en la nube; `DATABASE_URL` en `api/.env` (no commitear).
- **No usar `DATABASE_URL` como shadow DB**; migraciones SQL a mano con backfill cuando haga falta.
- **Rendimiento:** cada línea de log de petición trae `q=` (operaciones de BD de esa petición; cada una es al menos un viaje a la base). Para auditar qué consultas hace cada endpoint: `QUERY_TRACE=1 pnpm test:integration` imprime `[q] <request-id> Modelo.operación` por consulta, y `QUERY_DELAY_MS=80` simula la latencia de una BD remota en cada viaje para medir tiempo real (solo para medir; nunca en producción). Las consultas independientes de un endpoint se piden con `Promise.all` (p. ej. reporte del reloj y asistencia semanal). Lecturas repetidas por petición van con caché (`sysConfigService.get` cachea también claves ausentes; `tenantCalendar` cachea zona y semana del cliente 60 s y se invalida al cambiarlas).
- El API escucha hasta cargar la matriz de permisos (`src/index.ts`): antes, cada petición de un reinicio respondía 403.
- `pnpm cutover` hace `migrate deploy` + reseed forzado — destructivo, solo si se pide.

## Web (`web/`)

- **Stack**: React 19, Vite 6, TS 5.7, Redux Toolkit, React Router 7, Tailwind 4, design system `@axzydev/axzy_ui_system`, i18next (es/en), Ably, `@react-pdf/renderer`, yup, axios. También app de escritorio con Electron (`pnpm desktop`).
- **Arquitectura**: Feature-Sliced Design — `src/app` (bootstrap, router, guards), `entities` (API + modelos + slices), `features` (casos de uso: `model/use*.ts` + `ui/`), `widgets` (composición, PDFs), `pages` (rutas), `shared` (api, ui, lib, i18n).
- **Alias**: `@app`, `@entities`, `@features`, `@pages`, `@widgets`, `@shared`.
- **Roles** (claves en inglés, nombres en español): `ADMIN` y `SUPPORT` (equipo TimeManager), `CLIENT_ADMIN`, `HUMAN_RESOURCES` y `CLIENT_STAFF` (cliente). Viven en la tabla `roles`; catálogo y matriz en `api/prisma/seed-data/{roles,role_permissions}.json`. La UI se gobierna por permisos (`useCan`), no por clave de rol.
- **Mascota**: Tic (canvas 8-bit, sin imágenes) en `shared/ui/tic` (`Tic`, `TicState`, `TicAvatar`, `Escena`), `shared/ui/tic-chat` y `shared/ui/tic-confirm`; textos en el namespace i18n `tic`. Ayuda en todas las pantallas: `features/help/help-assistant` (contenido en el namespace `help`).
- **Carga**: un solo indicador, el esqueleto de `ITPage`. Página completa → `<ITPage loading>`; bloque dentro de una página o diálogo → `ContentSkeleton` (`shared/ui/content-skeleton`). Tablas → `DataTable` (`shared/ui/data-table`, envuelve `ITDataTable` con filas fantasma en lugar de su spinner). No usar spinners, Lottie, `ITDataTable` directo, textos «Cargando…» ni `TicState` para cargar.
- **Tablas que leen datos de la página**: `ITDataTable` no vuelve a pedir datos cuando cambia `fetchData`. Si `fetchData` lee filas o filtros del componente, pasa esos datos (memorizados) en `refreshOn` del `DataTable`; recarga la página actual sin perder página ni orden.
- **Inicio (`/`)**: consola de plataforma para ADMIN/SUPPORT sin cliente elegido; inicio del cliente (`features/home/client-overview`) en cualquier otro caso.
- **Multi-cliente**: el login toma el cliente del subdominio (`acme.localhost:5006` en local); ADMIN/SUPPORT eligen cliente en la barra superior (`X-Tenant-Id`).
- **Mapa detallado de módulos frontend**: `web/docs/MODULES.md`.
- **Comandos**:
  - Dev: `pnpm dev` (puerto 5006, strictPort)
  - Build: `pnpm build` (dev mode) / `pnpm build:prod` · Lint: `pnpm lint`
  - Escenarios Gherkin en español (`playwright-bdd`): `tests/features/*.feature` con pasos en `tests/steps/`; corren sobre el mismo stack aislado del E2E (base local `tm_e2e`). `pnpm test:bdd`, `pnpm test:bdd:headed` (navegador visible) y `pnpm test:bdd:ui` (paso a paso). El paso `Y tomo una captura "nombre"` adjunta la pantalla al reporte `playwright-report-bdd/`

## Reglas de trabajo

- **Idioma**: documentación y UI en español (i18n es/en en `shared/i18n/locales/`).
- **QA tras cambios**: `tsc` (build), `lint` y pruebas unitarias del módulo tocado.
- **No correr E2E salvo que el usuario lo pida explícitamente.**
- Sin comentarios en código salvo casos no obvios (convención del repo).
- **Errores:** nada técnico llega a la persona. Los errores técnicos llevan un código de soporte `[AX-NN]` con mensaje amable (diccionario en `docs/CODIGOS_DE_ERROR.md`); en la web se muestran con `errorMessage(error, respaldo)` de `@shared/api/errors`, nunca con `error.message`.
- Correos: plantillas en `api/src/core/services/email-templates.ts`, siempre por la cola (`enqueueEmail`/`enqueueNotificationEmail`), nunca `sendEmail` desde un request. Detalle en `docs/modules/email.md`.
- Relojes: la URL de cada reloj vive en la BD (alta desde la web); el `.env` solo trae `TIME_CLOCK_USER/PASS` y la estación de huellas. `CHECADOR_URL` ya no se usa.
- Sensibilidad de datos: marcajes, geolocalización y biometría son datos personales sensibles — cifrado, acceso por rol, consentimiento (ver sección 5 de `docs/RH_MODULO_STANDALONE.md`).
- Git: rama `main`, un solo repo (`maag070208/TimeManager`). CI propio en `.github/workflows/ci.yml` (quality, integración, imágenes y E2E manual; las pruebas de la app de `checklab/` se quitaron mientras el producto sea solo web); los workflows heredados del producto anterior ya se eliminaron.

## Pendientes conocidos

- Requisitos STPS (formato, retención, integridad) aún no publicados — validar con asesor legal antes de vender como "cumple NOM" (ver `docs/NOM_CUMPLIMIENTO.md`).
- Acciones del usuario: rotar la app key de Ably (L-20), cerrar el bucket S3 en AWS, precios definitivos de los 3 planes y dominio de producción.
