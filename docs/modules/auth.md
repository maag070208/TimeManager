# auth — Autenticación y sesión

Login por usuario/contraseña con JWT, refresh de token, sesión actual, cambio de contraseña y
**verificación en dos pasos (TOTP) obligatoria para el equipo de plataforma**. Soporta contraseña
provisional (`mustChangePassword`) que obliga a cambiarla al primer ingreso: el API la exige en el
servidor (403 `PASSWORD_CHANGE_REQUIRED` en cualquier ruta salvo `GET /me` y `POST /change-password`),
no solo la web. La contraseña nueva exige mínimo 12 caracteres (altas, reset del admin y cambio
propio).

## Endpoints

`POST /login`, `GET /branding` (público, branding del cliente para login; un cliente suspendido regresa `suspended: true` y el login muestra «Acceso suspendido» en lugar de «Cliente no encontrado»), `POST /refresh`,
`GET /me` (sesión), `POST /change-password`.

2FA de plataforma:

| Endpoint | Auth | Qué hace |
|---|---|---|
| `POST /auth/totp/enroll` | `enrollmentToken` (JWT 5 min) | Crea (o devuelve) el secreto TOTP y la URI `otpauth://` del QR |
| `POST /auth/totp/enroll/confirm` | `enrollmentToken` | Valida el primer código, activa el 2FA y devuelve la sesión + 8 códigos de respaldo |
| `POST /auth/totp/verify` | `challengeToken` (JWT 5 min) | Completa el login con un TOTP o un código de respaldo (un solo uso) |
| `POST /auth/totp/disable` | Bearer + contraseña + código | Desactiva el 2FA de la propia cuenta |
| `POST /auth/totp/backup-codes` | Bearer + contraseña + código | Rota los 8 códigos de respaldo |

`/auth/totp/enroll/confirm` y `/auth/totp/verify` tienen rate limit de 10 intentos por minuto por IP
(`RATE_LIMIT_TOTP_MAX`): son intentos de adivinar 6 dígitos.

## Modelos

`User` (credenciales, rol base, `totpSecret` cifrado, `totpEnabledAt`, `totpBackupCodes` hasheados),
`Role`.

## Verificación en dos pasos (TOTP) del equipo de plataforma

Aplica solo a usuarios **sin cliente** (`tenantId NULL`) con rol `ADMIN` o `SUPPORT`. Las cuentas de
cliente entran como siempre, con o sin 2FA activo.

Flujo (`services/totp.service.ts` + `services/totp-policy.ts`, algoritmo en `core/utils/totp.ts`):

1. `POST /auth/login` con credenciales válidas de plataforma, con `TOTP_ENFORCED` activo:
   - sin TOTP confirmado → `200 { totpRequired: "enroll", enrollmentToken }` (sin tokens ni usuario);
   - con TOTP activo → `200 { totpRequired: "verify", challengeToken }`.
   Las cuentas de cliente y la plataforma con `TOTP_ENFORCED=0` reciben el `LoginResponse` normal.
2. `POST /auth/totp/enroll` devuelve `{ secret, otpauthUri }`. El secreto es base32 de 160 bits y se
   guarda cifrado con `core/utils/crypto` (`sealText`/`openText`); reabrirlo devuelve el mismo.
   Si el secreto pendiente (sin confirmar) se cifró con otra clave —otro entorno sobre la misma
   base, p. ej. el API local con la BD de Railway— se descarta y se genera uno nuevo en vez de
   responder 500 (`AX-04`).
3. `POST /auth/totp/enroll/confirm` con el primer código activa `totpEnabledAt`, guarda los 8 códigos
   de respaldo hasheados (sha256) y devuelve el `LoginResponse` **más** `backupCodes` (se muestran una
   sola vez).
4. `POST /auth/totp/verify` acepta un TOTP de 6 dígitos (SHA1, 30 s, ventana ±1 paso) o un código de
   respaldo; el de respaldo se consume y no vuelve a servir. Devuelve el `LoginResponse`.
5. Los JWT de los pasos 1-3 llevan `purpose: "totp"` y etapa (`enroll`/`verify`), duran 5 minutos y
   **no sirven como access token ni como refresh**: `verifyToken` los rechaza, `authenticate` responde
   401 `INVALID_TOKEN` y el refresh 401 `INVALID_REFRESH_TOKEN`. Un token de una etapa no sirve para
   la otra (401 `TOTP_TOKEN_INVALID`).
6. Defensa en profundidad: un access token de plataforma emitido antes de activar `TOTP_ENFORCED`
   recibe 403 `TOTP_REQUIRED` en cualquier ruta salvo `/auth/totp/*`; el siguiente login pide el alta.
7. `disable` y `backup-codes` exigen contraseña (`INVALID_PASSWORD`) y un código vigente
   (`TOTP_CODE_INVALID`) y quedan en auditoría (`USER_TOTP_ENABLED`, `USER_TOTP_DISABLED`,
   `USER_TOTP_BACKUP_CODES_ROTATED`).

Códigos de error nuevos (i18n es/en): `TOTP_REQUIRED` (403), `TOTP_TOKEN_INVALID` (401),
`TOTP_CODE_INVALID` (401), `TOTP_ALREADY_ENABLED` (409), `TOTP_NOT_ENABLED` (409).

### `TOTP_ENFORCED`

Obligatorio por defecto (`true` salvo `NODE_ENV=test`). Valores:

- `TOTP_ENFORCED=1`: obligatorio aunque `NODE_ENV=test` (lo usa `tests/integration/totp.flow.test.ts`).
- `TOTP_ENFORCED=0`: apagado; útil en bots/QA locales (`pnpm qa:bots`) y pruebas que no tocan 2FA.
- Sin definir: `true` en producción/desarrollo y `false` en `NODE_ENV=test` para no romper las suites.

## Frontend

`pages/auth/LoginPage`, `features/auth/login` (formulario de credenciales + pasos `TotpEnrollStep` y
`TotpVerifyStep`), sesión en `shared/api/session`, guardia global en `app/guards/PrivateRoutes.tsx`.
El login en dos pasos: credenciales → (reto) QR/código → códigos de respaldo → sesión. La sesión solo
se marca autenticada con el `LoginResponse` final (`sessionEstablished` en `entities/user/model/auth.slice.ts`);
el reto pendiente vive en `auth.totp` y se descarta al recargar. En el menú de la cuenta del equipo de
plataforma hay **Seguridad** (`/profile/security`) para regenerar códigos de respaldo y desactivar el
2FA (contraseña + código). Si una cuenta de plataforma se queda sin 2FA y el API responde
`TOTP_REQUIRED`, el cliente HTTP cierra la sesión y el login la lleva a configurarlo.

## Notas multi-tenant

- Login por cliente (F1A-04): `POST /login` acepta `tenant` (slug). Con slug busca `(tenantId, username)`; sin slug solo usuarios de plataforma. Cliente suspendido → 403 `TENANT_SUSPENDED`.
- Usuarios homónimos: la unicidad es `(tenantId, username)` (también email y employeeNumber); el personal de plataforma (`tenantId NULL`) usa un índice único parcial. Así `martin.amaro` puede existir en acme, ithub y axzydev, cada uno con su contraseña; el login exige el cliente por subdominio o ruta (`/#/<slug>/login`). Repetir username dentro del mismo cliente → 409 `USERNAME_TAKEN`. Cubierto por `tests/integration/tenancy.flow.test.ts`.
- JWT y refresh llevan `tenantId`; `/me` devuelve `tenant { id, slug, name, timezone }` (`null` = plataforma) y `totpEnabled` (`true` solo si el 2FA de plataforma está activo).
- `X-Tenant-Id` solo para ADMIN/SUPPORT de plataforma (validado contra `tenants`).
- Candado de plataforma en el login: el login **sin slug** es solo del equipo CheckLab. Si la petición trae `X-Client-Version: app/…` (la app de clientes) se exige `X-App-Variant: platform` (la app interna); si no, 403 `PLATFORM_LOGIN_WEB_ONLY`. La web (`web/…`) y las herramientas internas (sin `X-Client-Version`) siguen entrando. Está en `services/platform-access.ts` con prueba unitaria y de integración. El header no es un secreto: la barrera real son las credenciales del equipo y el 2FA TOTP para ADMIN/SUPPORT.
- Web (F1A-07): el slug sale del subdominio (`shared/api/tenant.ts`); el login muestra "Empresa: <slug>" o "Acceso del equipo de CheckLab". La app móvil se compila en dos variantes (`core/AppVariant.kt`): clientes con slug y la interna del equipo sin él (ver `checklab/README.md`).
- Pendiente: la app de escritorio (Electron) no tiene subdominio, así que hoy solo permite login de plataforma.
- Considerar por cliente: políticas de contraseña, bloqueo por intentos y, más adelante, SSO (Google/Microsoft) como feature de plan alto.
