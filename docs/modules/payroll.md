# Módulo `payroll` — nómina configurable

Cálculo de percepciones, deducciones y prestaciones **dentro de la plataforma**.
No timbra CFDI ni presenta ante el IMSS: esas integraciones son posteriores.

## Modelo

- `payroll_settings` (1 por cliente): salario diario por defecto, SBC, UMA, tope y
  multiplicadores de horas extra, aguinaldo, prima vacacional, vales, fondo de ahorro,
  PTU, prima de antigüedad, indemnización y **tablas ISR/IMSS en JSON** versionables.
- El motor (`services/payroll-engine.ts`) es puro: recibe configuración + periodo y
  devuelve conceptos con importe, gravado y exento.

## Endpoints

- `GET /payroll/settings` · `PUT /payroll/settings` (permiso `payroll.close`).
- `POST /payroll/calculate` (permiso `payroll.view`): sueldo, horas extra doble/triple,
  aguinaldo, prima vacacional, finiquito, PTU, vales, fondo, ISR e IMSS según configuración.
  Acepta `draft` (mismos campos que `PUT /payroll/settings`) para probar la configuración
  que está en pantalla sin guardarla; lo que no trae el borrador se toma de lo guardado.
  Sin salario diario responde 400 `PAYROLL_SALARY_REQUIRED` (nunca 500).

## Reglas

- La hora ordinaria = salario diario / horas base (default 8).
- El tope de horas dobles es configurable (default 9/semana); el excedente va triple.
- Exenciones de aguinaldo/prima/vales/fondo se configuran (UMA/mensual) y se prorratean.
- ISR: tarifa mensual en brackets `{lower, fixed, rate}` + subsidio; IMSS: cuotas
  `{workerPct, employerPct}` sobre SBC × días. Si están activos y falta la tabla, el
  cálculo falla con error explícito (nunca inventa tasas).
- PTU: `%` configurable, reparto 50 % días / 50 % salario con los totales del ejercicio.

## UI

`/payroll/settings` (Configuración → Nómina y prestaciones): captura de todos los
parámetros, tablas JSON y cálculo de prueba.

## Puestos (catálogo único, 2026-12-20)

El cliente maneja **departamentos y puestos**, nada más. Un puesto vive en
`payroll_positions` (nombre, salario diario y SBC, ambos opcionales) y cada
persona tiene uno (`users.payrollPositionId`); `users.jobTitle` guarda una copia
del nombre para reportes, PDF y correos, y la API la mantiene al asignar,
renombrar o dar de baja el puesto. Ya no existe un «cargo» aparte del puesto.

- El puesto se elige en la ficha de la persona (alta de cuenta y expediente) con
  un selector del catálogo que deja escribir uno nuevo. La API (`resolveJobPosition`
  en `payroll/services/job-position.ts`) acepta `payrollPositionId` o el texto
  `jobTitle`: un texto se liga al puesto con ese nombre (sin importar mayúsculas,
  reactivándolo si estaba de baja) o crea uno sin salario. Así siguen sirviendo
  las importaciones.
- Un puesto sin salario sale como «Sin salario» en la pre-nómina y no suma al
  costo semanal.
- Migración `20261220000000_job_positions_catalog`: el salario pasa a opcional y
  cada puesto escrito a mano se vuelve un puesto del catálogo que hereda el
  salario del puesto de nómina que la persona ya tenía. La columna
  `payroll_positions.jobTitle` queda en la base sin uso, para que el API anterior
  siga funcionando mientras se publica; se puede borrar después.

La pantalla `/payroll/settings` abre en **Puestos** (también en **Configuración →
Catálogos → Puestos**). La asignación masiva vive en `/payroll/assign`, con el
mismo patrón de Asignar horario; la pestaña **Configuración general** conserva la
configuración fiscal y de prestaciones.

Un puesto inactivo no puede asignarse: la API responde `PAYROLL_POSITION_INACTIVE`,
al desactivarlo se desasigna a su personal y un trigger de PostgreSQL en `users`
rechaza cualquier `payrollPositionId` inactivo, inexistente o de otro cliente.

Endpoints:
- `GET /payroll/positions` (`payroll.view`)
- `POST /payroll/positions` (`payroll.close`)
- `PATCH /payroll/positions/:id` (`payroll.close`)
- `PUT /payroll/positions/:id/assign` (`payroll.close`)

El motor de cálculo sigue aceptando `dailySalary` explícito; consumir el perfil
asignado en la pre-nómina queda como integración pendiente.
