# tenants — Clientes de la plataforma

Alta, consulta y suspensión de clientes (tenants) del SaaS. Solo personal de plataforma (usuarios sin `tenantId`); un usuario de cliente recibe 403 aunque tenga una excepción de permiso.

## Endpoints

| Método | Ruta | Permiso | Qué hace |
|---|---|---|---|
| `GET` | `/tenants` | `tenants.view` | Lista de clientes con `plan` (objeto resumido), `limits` (personal/relojes) y `usage` (`activeUsers` + `clocks`) |
| `GET` | `/tenants/:id` | `tenants.view` | Un cliente con plan, límites efectivos y uso |
| `POST` | `/tenants` | `tenants.manage` | Crea cliente + su `CLIENT_ADMIN` (`mustChangePassword`) + catálogos plantilla. Acepta `planId` (el admin debe caber en su límite de personal) y `punchChannels` (default `WEB`+`APP`). Sin `admin.password` genera una provisional y la devuelve **una sola vez** en `temporaryPassword` |
| `PATCH` | `/tenants/:id` | `tenants.manage` | Cambia `status` (ACTIVE/SUSPENDED), `name`, **`slug`** (subdominio; mismas reglas que el alta, repetido → 409 `TENANT_SLUG_TAKEN`; la dirección anterior deja de entrar de inmediato), `timezone`, **`planId`** (asignar/cambiar/quitar plan), `disabledModules` y **`punchChannels`** (al menos uno), y el override `employeeLimit` |
| `POST` | `/tenants/:id/impersonate` | `tenants.view` | **Entrar como cliente (F3-03)**: valida que el cliente exista y esté ACTIVE y registra `TENANT_IMPERSONATED`. No cambia la sesión: la operación sigue viajando como `X-Tenant-Id` |

- Inicio de semana: un cliente nuevo nace con `weekStartDay = 1` (lunes, `NEW_TENANT_WEEK_START_DAY` en `tenant.service.ts`); el default de la columna (miércoles) es del cliente original y no cambia a los existentes. El cliente lo elige en el asistente de configuración o en Configuración general. La vista del cliente (`TenantView`) trae `weekStartDay`, y la web lo guarda con el cliente elegido para que los filtros semanales de soporte usen la semana del cliente.
- Administrador del alta (`POST /tenants`): el `username` no puede ser genérico (`admin`, `administrador`, `root`, `usuario`, `test`, `soporte`…, `COMMON_ADMIN_USERNAMES`) y la contraseña, si se manda, lleva mínimo 12 caracteres; ambos → 400. La web propone el usuario a partir del nombre y una contraseña generada que se puede cambiar.
- `slug` = subdominio: minúsculas, números y guiones (máx. 40), normalizado a minúsculas. Reservados: `app`, `admin`, `api`, `www`, `static`, `cdn`, `mail`. Repetido → 409 `TENANT_SLUG_TAKEN`.
- Suspender corta en caliente: el login con ese slug da 403 `TENANT_SUSPENDED`, las sesiones vivas también (middleware `authenticate`) y el `X-Tenant-Id` de plataforma hacia ese cliente da 400 `INVALID_TENANT_HEADER`.
- Auditoría: `TENANT_CREATED`, `TENANT_UPDATED`, `TENANT_SUSPENDED`, `TENANT_REACTIVATED` y `TENANT_IMPERSONATED` (bitácora de plataforma, `tenantId` null; en la impersonación el `metadata` lleva `tenantId`, `slug` y `name` del cliente, y `userId`/`userName` del actor).
- Planes: el catálogo, las reglas de asignación y el enforcement de límites viven en [plans](plans.md). **Bajar de plan no borra datos**: solo bloquea altas nuevas si el uso queda por encima del límite.

## Permisos

`tenants.view` (ADMIN, SUPPORT) y `tenants.manage` (ADMIN), módulo "Plataforma" en `api/prisma/seed-data/permissions.json`. Se siembran insert-missing al arrancar.

## Branding por cliente (F3-05)

- `Tenant.brandColor` (`#RRGGBB`), `Tenant.logoDataUrl` (data URL PNG/JPEG/WebP, máx. ~512 KB decodificados) y `Tenant.emailFrom` (remitente propio; fallback `RESEND_FROM_EMAIL`). Se editan con `PATCH /tenants/:id` (solo plataforma, auditado con valor anterior/nuevo; `null` quita el branding).
- `/auth/me` expone `tenant.brandColor` y `tenant.logoDataUrl`; el login público usa `GET /auth/branding?tenant=<slug>` (sin sesión, devuelve `name`/`brandColor`/`logoDataUrl`, nulls si el cliente no existe).
- Web: el panel de login aplica logo/color/nombre del cliente, el sidebar usa logo/nombre y los **PDFs** (membrete de reportes y credencial) usan nombre/logo/color. La **cola de correo** usa el logo inline y el color del cliente en las plantillas y envía con `emailFrom` (fallback `RESEND_FROM_EMAIL`). **Pendiente:** pantalla de branding en la consola de clientes (hoy por API) y dominio del remitente verificado en Resend.

## Modelos

`Tenant` (datos, plan y branding: `brandColor`, `logoDataUrl`, `emailFrom`; `planId` → `Plan`); crea un `User` (`CLIENT_ADMIN`) y copia `RemovalCategory`/`DocumentType` desde `seed-data/tenant_template_catalogs.json` (`seedTenantTemplateCatalogs`).

## Frontend

- `entities/tenant` (tipos + `tenantApi`).
- `features/tenant/tenant-switcher`: en la barra superior. Usuario de cliente: nombre de su empresa. Plataforma con `tenants.view`: selector de cliente; la elección se guarda en `localStorage` (`tm_selected_tenant_v1`), viaja como `X-Tenant-Id` (interceptor en `shared/api/client.ts`) y recarga la app al cambiar. Un `X-Tenant-Id` rechazado borra la elección.
- Login: el slug sale del subdominio (`shared/api/tenant.ts`, `tenantSlugFromHost`): `acme.localhost:5006` en local, `acme.<TENANT_BASE_DOMAIN>` en producción. El dominio base se lee en runtime (`TENANT_BASE_DOMAIN` del contenedor web → `config.js`) y, si falta, de `VITE_TENANT_BASE_DOMAIN` en build; sin dominio base cada cliente entra por su ruta (`/#/<slug>/home`) y la consola muestra esa URL. Puesta en marcha: [OPERACION_PRODUCCION](../OPERACION_PRODUCCION.md#subdominios-de-clientes); `app.`/`admin.`/`www.` o sin subdominio = plataforma.
- Consola de plataforma en `/` (sin cliente elegido): `pages/home/PlatformHomePage` + `features/tenant/tenants-console` (tabla `ITDataTable` con estado, plan y uso/límite de personas, relojes y módulos, y botón **Nuevo cliente** que abre `/tenants/new` (`pages/tenants/TenantCreatePage` + `CreateTenantForm`, con `tenants.manage`): formulario a página completa con cuatro secciones numeradas —empresa y dirección de entrada, plan en tarjetas, canales de checada, administrador (usuario propuesto a partir del nombre y contraseña inicial generada, ambos editables)— y resumen vivo; al crear muestra una sola vez entrada, usuario y contraseña con copiar, abrir su login, ver cliente y qué sigue. El flujo alta → login por subdominio → cambio obligatorio de contraseña está cubierto en `api/tests/integration/tenant-onboarding.flow.test.ts`; al hacer clic en una fila se abre el detalle). Las acciones por cliente viven en el detalle (`pages/tenants/TenantDetailPage`): **Editar** (nombre, zona horaria y subdominio, `TenantEditDialog`), **Relojes**, **Agente del reloj**, **Abrir sitio**, **Suspender/Reactivar** y **Entrar como soporte** (`useTenantActions`); Editar y Suspender solo con `tenants.manage`. "Entrar" llama primero a `POST /tenants/:id/impersonate` (auditoría) y solo entonces guarda la elección (`setSelectedTenant`) y recarga con `X-Tenant-Id`. Sin dominio propio (`TENANT_BASE_DOMAIN` vacío, modo ruta `/#/<slug>`) el sitio del cliente comparte origen y sesión con la consola, así que **Abrir sitio** y el enlace de la tabla hacen lo mismo que **Entrar** y el alta no muestra «abrir su login» (`tenantSiteIsSeparate` en `shared/api/tenant.ts`).
- `useClientContext` (`features/tenant/tenant-switcher`): `isPlatform`, `client` y `platformWithoutClient`. Sin cliente elegido solo se abren `PLATFORM_PATHS` (`/`, `/notifications`, `/roles`, `/plans`).
- **App interna** (`checklab/`, variante `AppVariant.PLATFORM`, se instala como "CheckLab Admin"): consola de plataforma con lista/ficha/alta de clientes (credenciales del admin una sola vez), planes (alta/edición/baja) y **Operar cliente** — llama primero a `POST /tenants/:id/impersonate` (auditoría) y solo entonces guarda el cliente en el almacén cifrado; desde ahí `X-Tenant-Id` viaja en cada petición y el menú del cliente se abre completo, con la barra "Operando X · Salir". La app de clientes no incluye estas pantallas ni acepta cuentas de plataforma (ver `checklab/README.md` y `docs/modules/auth.md`).

## Notas multi-tenant

- El servicio corre todo en `runWithTenant(null, …, true)`: la tabla `tenants` y los conteos son de plataforma aunque ADMIN venga con `X-Tenant-Id`.
- CORS: `WEB_ORIGIN` acepta lista separada por comas y comodín de subdominio (`http://*.localhost:5006`, `https://*.timemanager.mx`) — `api/src/core/config/cors-origin.ts`.

## Módulos por cliente (2026-11-06)

`Tenant.disabledModules` guarda los módulos apagados por la plataforma. El
detalle del cliente (`/tenants/:id`) permite activarlos/apagarlos; la web
oculta el menú y bloquea la ruta directa con `isPathInDisabledModule`. El
catálogo de módulos vive en `web/src/shared/lib/tenant-modules.ts`.

## Canales de checada (2026-11-12)

`Tenant.punchChannels` (`PunchChannel[]`: `WEB`, `APP`, `CLOCK`) guarda por
dónde puede checar el personal de cada cliente. Los define la plataforma y
nunca queda vacío (el DTO exige mínimo uno; el default del alta es
`WEB`+`APP`). Es ortogonal a los módulos: no confundir "el cliente no tiene
reloj" con "el cliente no tiene Asistencia".

- **API**: `punchChannels` viaja en `/auth/me` (`user.tenant.punchChannels`),
  en `GET /tenants`/`GET /tenants/:id` y se cambia con `PATCH /tenants/:id`
  (auditado con valor anterior/nuevo). `GET /nom/me/telework` deriva
  `punchChannels`, `canPunchWeb`, `canPunchApp` y `canPunchRemote` (cualquier
  canal remoto); `POST /nom/me/punch` valida el canal con el header
  `X-Punch-Source: WEB|APP` y responde 403 `PUNCH_CHANNEL_DISABLED` si ese
  canal no está contratado.
- **Web, consola de plataforma**: pestaña **Módulos** del detalle del cliente →
  tarjeta **Canales de checada** con toggles WEB/APP/CLOCK que llaman
  `tenantApi.update(id, { punchChannels })` (no deja apagar el último); el
  alta de cliente (`CreateTenantForm` + `useCreateTenant`) trae los tres
  checkboxes con `WEB`+`APP` marcados.
- **Web, vista del cliente**: `shared/lib/punch-channels.ts`
  (`punchChannelsOf`/`hasPunchChannel`) + `entities/user/usePunchChannels.ts`
  resuelven el canal del cliente de la sesión (o del cliente elegido por
  soporte, guardado en `SelectedTenant`). Sin canal `CLOCK` desaparecen de la
  UI los pasos/avisos/pendientes "sin reloj", el tab de reloj del empleado, el
  "Modo de checada", el número de reloj en pre-nómina y las rutas/menú del
  checador (`RequiresPunchChannel` en `app/guards` + `punchChannel` en
  `entities/permission/model/screens.ts`). El **reporte de Asistencias**
  (`/hr/time-clock/entries-exits`) se queda: se alimenta del flujo unificado
  de checadas web/app/reloj y solo pierde el aviso/CTA de vincular personas al
  reloj.
- **App móvil (checklab)**: manda `X-Punch-Source: APP` y gatea la checada por
  `canPunchApp` del mismo `/nom/me/telework`.
