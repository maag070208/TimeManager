# Ayuda de Tic: matriz de pantallas

Qué cubre Tic en cada pantalla del menú. El contenido vive en `web/src/shared/i18n/locales/{es,en}/help.json` y el motor en `web/src/features/help/help-assistant` y `web/src/shared/ui/guided-tour` (detalle en `web/docs/MODULES.md`).

- **Sugerencias:** consejos de la pantalla en el panel de Tic.
- **Conoce la pantalla:** recorrido que señala sus partes.
- **Guías clic por clic:** Tic señala el botón real, espera el clic y sigue hasta guardar.
- **Probada:** el 2026-12-10 se abrió cada paso en localhost con el cliente PANADERIA, sin guardar nada (la base de `api/.env` tiene datos reales). Las guías de pedir y aprobar se completaron guardando de verdad en el cliente «Empresa de Pruebas» (`pruebas`).
- `*` Solo para clientes con reloj checador. `†` Solo para el equipo de CheckLab. Se abrieron en el navegador comprobando que cada botón y campo aparece («Empresa de Pruebas» tiene canal de reloj pero ningún reloj físico; plataforma con `pruebas.plataforma`), sin guardar nada.

| Pantalla | Ruta | Sugerencias | Conoce la pantalla | Guías clic por clic |
|---|---|---|---|---|
| Inicio | `/` | Sí | Sí | Ver quién no ha llegado hoy (2 pasos; solo el primer paso) |
| Mi jornada | `/mi-jornada` | Sí | Sí | Checar mi entrada o salida (3 pasos; no se pulsó el botón de checar)<br>Pedir que corrijan una checada (7 pasos; completa)<br>Pedir vacaciones o un permiso (5 pasos; completa) |
| Personal · Empleados | `/employees` | Sí | Sí | Dar de alta a una persona (6 pasos)<br>Corregir los datos de una persona (3 pasos)<br>Dar de alta a muchas personas con Excel (2 pasos; solo el primer paso)<br>Cambiar la contraseña de alguien (4 pasos)<br>Compartir el código de la empresa (1 paso) |
| Personal · Expedientes | `/employees/records` | Sí | Sí | Avisar a quien le faltan documentos (2 pasos)<br>Subir un documento al expediente (2 pasos; solo el primer paso) |
| Personal · Reportes de personal | `/employees/disciplinary-reports` | Sí | Sí | Levantar un acta o reporte (5 pasos) |
| Personal · Acuerdos con el personal | `/hr/jornada-acuerdos` | Sí | Sí | Registrar un acuerdo de jornada (6 pasos)<br>Atender una checada por corregir (2 pasos; completa)<br>Publicar el aviso de privacidad (4 pasos) |
| Asistencia · Asistencias | `/hr/time-clock/entries-exits` | Sí | Sí | Ver las asistencias de una persona (3 pasos)<br>Descargar las asistencias (2 pasos) |
| Asistencia · Vacaciones y permisos | `/hr/leave` | Sí | Sí | Aprobar vacaciones o permisos (2 pasos; completa) |
| Asistencia · Teletrabajo (NOM-037) | `/teletrabajo` | Sí | Sí | Escribir la política de teletrabajo (3 pasos)<br>Registrar a alguien en teletrabajo (5 pasos) |
| Asistencia · Reloj: checadas* | `/hr/time-clock` | Sí | Sí | Ver las checadas del reloj de una persona (3 pasos) |
| Asistencia · Reloj: personal* | `/hr/time-clock/employees` | Sí | Sí | Vincular a alguien con su número del reloj (4 pasos; solo el primer paso: el reloj no tiene números) |
| Horarios y nómina · Calendario de horarios | `/schedules` | Sí | Sí | Crear un horario (5 pasos)<br>Cambiar un horario (3 pasos) |
| Horarios y nómina · Asignar horarios | `/schedules/assign` | Sí | Sí | Asignarle un horario a alguien (4 pasos) |
| Horarios y nómina · Tiempo extra | `/schedules/overtime/approval` | Sí | Sí | Aprobar horas extra (2 pasos; solo quien puede aprobar; falta el último paso: no había horas extra pendientes) |
| Horarios y nómina · Pre Nómina | `/schedules/payroll` | Sí | Sí | Revisar y cerrar la Pre Nómina (4 pasos)<br>Descargar la Pre Nómina en Excel (2 pasos) |
| Horarios y nómina · Ajustes de nómina | `/payroll/settings` | Sí | Sí | Agregar un puesto con salario (nómina) (4 pasos)<br>Asignar personal a un puesto (2 pasos; solo el primer paso) |
| Configuración · Panel del reloj* | `/time-clocks/dashboard` | Sí | Sí | Revisar si el reloj está funcionando (2 pasos; sin probar: necesita un reloj dado de alta) |
| Configuración · Configuración del sistema | `/settings/general` | Sí | Sí | Cambiar el día en que empieza la semana (2 pasos)<br>Configurar la checada web (2 pasos) |
| Configuración · Catálogos | `/settings/catalogs` | Sí | Sí | Agregar un departamento (5 pasos)<br>Agregar un puesto con su salario (6 pasos)<br>Editar un registro del catálogo (5 pasos)<br>Dar de baja un registro del catálogo (4 pasos)<br>Agregar un tipo de permiso (4 pasos) |
| Configuración · Auditoría | `/audit` | Sí | Sí | Buscar quién cambió algo (3 pasos) |
| Plataforma · Clientes† | `/tenants` | Sí | Sí | Dar de alta un cliente (6 pasos; sin guardar) |
| Plataforma · Planes† | `/plans` | Sí | Sí | Crear un plan (5 pasos; sin guardar)<br>Cambiar un plan (3 pasos; sin guardar) |
| Plataforma · Roles y permisos† | `/roles` | Sí | Sí | Crear un rol (3 pasos; sin guardar)<br>Probar qué ve un rol (1 paso) |

**Totales:** 23 pantallas, 23 con sugerencias, 23 con recorrido y 44 guías.

## Fuera de esta matriz

- Pantallas de detalle (expediente de una persona, formulario de horario, detalle de cliente): las guías llegan a ellas desde la lista.
- Pantallas del reloj que no están en el menú (`/hr/time-clock/roster`, `/time-clocks/people`, `/time-clocks/inspect`, `/time-clocks`): toman las sugerencias de la pantalla padre.

## Al cambiar un botón

Las guías encuentran botones por su texto (`label`), por `data-tour` o por selector. Si cambias el texto de un botón o el `name` de un campo, actualiza ese texto en `help.json` en español e inglés.

Cada guía empieza en su ruta y se cierra si la persona se va a otra pantalla. Un paso no debe apuntar a algo que solo aparece tras otra acción sin un paso de clic antes (p. ej. abrir la pestaña o elegir «Personalizado»): la guía se quedaría esperando.

Dos pruebas lo cuidan (`pnpm test:unit` en `web`):
- `helpContent.test.ts`: ambos idiomas tienen las mismas guías y pasos.
- `helpGuides.screens.test.ts`: cada paso apunta a un `data-tour`, un `name` o un texto de botón que existe en el código o en las traducciones. Si renombras algo sin actualizar la guía, falla.
