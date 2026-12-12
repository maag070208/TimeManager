# Paquete de revisión legal — acuerdos de jornada

Fecha: 2026-11-05. Estado: **borrador para revisión con abogado**. No sustituye la validación legal.

## 1. Decisiones del plan §7 y cómo quedaron configurables

| Decisión | Postura inicial implementada | Configuración |
|---|---|---|
| D-1 Representación sindical | Convenio **COLECTIVO** exige parte `UNION`; individual puede aceptar el trabajador | `nom_settings.requireUnionForCollective` (default `true`) |
| D-2 Reloj vs remoto el mismo día | Un solo flujo: las checadas de reloj y web/app se mezclan cronológicamente (la persona puede usar canales distintos en la misma jornada) | `tenants.punchChannels` define los canales del cliente; flag `remoteCountsForWorkday` controla si el remoto suma jornada |
| D-3 Firma del patrón | Usuario RH autorizado + hash SHA-256 + IP + fecha, ligado a la versión | pendiente validar si se exige documento/e.firma adjunto |
| D-4 Checada web sin acuerdo | Bloqueada por defecto hasta aceptar un acuerdo con método `REMOTE` | `nom_settings.blockRemoteWithoutAgreement` (default `true`) |
| D-5 Formato del export | Layout propio versionado `stps-registro-jornada-v2` hasta que publique la STPS | ver [STPS_ADAPTACION.md](STPS_ADAPTACION.md) |

## 2. Textos a validar

### 2.1 Acuerdo de método de registro (trabajador ↔ patrón)

Texto vigente que devuelve `GET /nom/me/record-agreement/proposal`:

> Acuerdo de método de registro de jornada. El registro se lleva con los métodos
> marcados; las correcciones se hacen por ajuste documentado y aprobado, con hora
> del servidor. Ambas partes (trabajador y patrón) conservan una copia y pueden
> consultar el historial.

Métodos disponibles: `CLOCK` (reloj), `REMOTE` (web/app), `ACCESS` (control de acceso).
Política de redondeo: «Minutos exactos; el redondeo es solo para nómina».
Reglas de corrección: «Toda corrección pasa por ajuste documentado y aprobado».
Evidencia: hash SHA-256 del texto+métodos+versión+fecha, aceptación del trabajador y firma del patrón.

**Preguntas al abogado**

1. ¿El texto cubre los requisitos de prueba plena del art. 132 fr. XXXIV?
2. ¿La firma del patrón con usuario RH + hash/IP es suficiente o se requiere e.firma/documento firmado?
3. ¿Se debe entregar copia al trabajador? ¿En qué medio queda constancia?
4. ¿Los métodos `ACCESS` y `REMOTE` requieren consentimiento adicional (biometría, geolocalización)?

### 2.2 Convenio de distribución de jornada (art. 59)

Datos que captura el sistema:

- **Individual:** persona, vigencia, texto de lo acordado, «no puede salir a comer» (art. 64) y
  aceptación de la persona con hash/IP.
- **De grupo:** tipo (reglamento interior, contrato colectivo o convenio con el sindicato), horarios
  a los que aplica, vigencia, folio o fecha de depósito, acta adjunta y si reparte horas (art. 59) o
  la comida cuenta como trabajada (art. 64). No se acepta persona por persona: el personal de esos
  horarios lo ve en Mi jornada.
- Con acuerdo individual y de grupo a la vez, el cálculo aplica lo más favorable para la persona
  (arts. 394 y 396).

**Preguntas al abogado**

1. ¿Es correcto que el acuerdo de grupo no requiera aceptación individual y que baste registrar el
   acta? ¿Qué constancia de que el personal lo conoció conviene guardar (art. 425)?
2. ¿Qué debe contener la evidencia del convenio (acta, firmas, asamblea)?
3. ¿La distribución puede incluir días de hasta 12 h sin rebasar el promedio semanal?
4. ¿Cómo se documenta el cambio a 46 h de 2027 y su vigencia?

## 3. Lo que el sistema ya garantiza (evidencia)

- Checadas inmutables por trigger; ajustes con aprobador distinto y auditoría.
- Ajustes aprobados (reloj o web) modifican jornada, prenómina y export.
- Versiones append-only del acuerdo de método; se reconstruye qué texto aceptó cada parte.
- Historial de verificaciones y cierres de prenómina con snapshot firmado.
- Export con SHA-256 sobre el texto final y detalle de marcajes.
- Retención con piso legal y archivo auditable.

## 4. Entregables para el abogado

- [ ] Texto del acuerdo de método (incluido arriba).
- [ ] Plantilla de convenio art. 59 (evidencia y aceptación).
- [ ] Ejemplo de export v2 con hash (`GET /nom/export/stps?...`).
- [ ] Matriz de decisiones §1 y configuración por cliente.
- [ ] Contrato de confidencialidad/encargo de tratamiento de datos (si aplica).
