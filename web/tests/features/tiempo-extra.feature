# language: es
Característica: Tiempo extra de la semana en una sola pantalla
  Para pagar solo el tiempo extra que sí se autorizó
  como administrador del cliente
  quiero revisar por persona los días con extra y confirmar su semana

  Escenario: Una sola semana y una sola tabla por persona
    Dado que inicié sesión en "acme" como "acme.admin"
    Cuando abro tiempo extra
    Entonces veo los indicadores de la semana
    Y veo a una persona con días por revisar
    Y ya no veo el texto "Horas extra por semana (LFT 2026)"

  Escenario: No se confirma la semana con días por revisar
    Dado que inicié sesión en "acme" como "acme.admin"
    Cuando abro tiempo extra
    Y reviso a la persona con días por revisar
    Entonces el botón "Confirmar semana" está deshabilitado
    Y veo el texto "Aprueba o rechaza primero sus días pendientes"

  Escenario: Rechaza un día, aprueba el resto y confirma la semana
    Dado que inicié sesión en "acme" como "acme.admin"
    Cuando abro tiempo extra
    Y reviso a la persona con días por revisar
    Y rechazo su primer día pendiente con el motivo "No se autorizó"
    Y apruebo sus días pendientes
    Entonces el botón "Confirmar semana" está habilitado
    Cuando confirmo su semana
    Entonces veo el texto "Semana confirmada: sus días ya no cambian."
    Y ya no hay botones para aprobar
    Y tomo una captura "semana-confirmada"

  Escenario: Recursos Humanos solo consulta lo aprobado
    Dado que inicié sesión en "acme" como "acme.rh"
    Cuando abro tiempo extra
    Entonces no veo el indicador "Por aprobar"
    Y ya no hay botones para aprobar
