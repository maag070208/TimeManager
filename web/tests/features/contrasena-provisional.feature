# language: es
Característica: Contraseña provisional
  Para no repetir lo que acabo de escribir
  como administrador de un cliente nuevo
  quiero crear mi contraseña justo después de entrar con la provisional

  Antecedentes:
    Dado que la plataforma dio de alta un cliente nuevo
    Cuando su administrador entra con la contraseña provisional

  Escenario: Crea su contraseña sin volver a escribir la provisional
    Entonces veo el texto "Crea tu contraseña"
    Y no se pide la contraseña actual
    Y tomo una captura "cambio-de-contraseña"
    Cuando escribo la contraseña nueva "NuevaClave123!" dos veces
    Y tomo una captura "contraseña-lista"
    Y pulso el botón "Guardar y entrar"
    Entonces ya no veo el texto "Crea tu contraseña"
    Y veo el texto "Hola, Admin"

  Escenario: Después de recargar sí se pide la contraseña actual
    Entonces no se pide la contraseña actual
    Cuando recargo la página
    Entonces se pide la contraseña actual
