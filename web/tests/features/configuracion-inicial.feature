# language: es
Característica: Configuración inicial del cliente
  Para que cada empresa tenga sus propios catálogos desde el principio
  como administrador del cliente
  quiero un asistente que me pida departamentos, puestos, el inicio de semana y cómo checa mi personal

  Antecedentes:
    Dado que inicié sesión en "acme" como "acme.admin"
    Y voy a "#/settings/setup"

  Escenario: Doy de alta un departamento y un puesto desde el asistente
    Cuando agrego el departamento "Almacén"
    Entonces veo el departamento agregado
    Cuando pulso el botón "Continuar"
    Y agrego el puesto "Almacenista" con salario "350"
    Entonces veo el puesto agregado
    Cuando pulso el botón "Continuar"
    Y elijo que la semana empieza en "Lunes"
    Entonces veo el texto "Tu semana quedaría"
    Cuando pulso el botón "Continuar"
    Y elijo la checada "Solo entrada y salida"
    Y pulso el botón "Continuar"
    Entonces veo el texto "Tu empresa ya tiene su base"
    Y tomo una captura "configuracion-inicial"

  Escenario: Un salario de 0 no se acepta
    Cuando pulso el botón "Continuar"
    Y escribo el puesto "Cajero" con salario "0"
    Entonces veo el texto "Debe ser mayor a 0"
    Y el botón "Agregar" está deshabilitado

  Escenario: El asistente se puede dejar para después
    Cuando pulso el botón "Terminar después"
    Entonces veo el texto "Primeros pasos"
