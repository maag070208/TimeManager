# language: es
Característica: Acceso multi-cliente
  Para que cada cliente vea solo lo suyo
  como persona de un cliente
  quiero entrar por el subdominio de mi empresa

  Escenario: El administrador del cliente entra por su subdominio
    Dado que abro el acceso del cliente "acme"
    Cuando inicio sesión como "acme.admin"
    Entonces estoy dentro de la app
    Y veo el texto "Hola, Ana"

  Escenario: La sesión sobrevive a recargar la página
    Dado que inicié sesión en "acme" como "acme.admin"
    Cuando recargo la página
    Entonces veo el texto "Hola, Ana"

  Escenario: El administrador de plataforma entra sin subdominio
    Dado que abro el acceso de plataforma
    Cuando inicio sesión como "e2e.admin"
    Entonces estoy dentro de la app

  Esquema del escenario: Un acceso no válido se queda en el formulario
    Dado que abro <acceso>
    Cuando inicio sesión como "<usuario>" con la contraseña "<contraseña>"
    Entonces sigo en el formulario de acceso

    Ejemplos:
      | acceso                       | usuario    | contraseña      |
      | el acceso del cliente "acme" | acme.admin | contraseña-mala |
      | el acceso de plataforma      | acme.staff | E2ePrueba123!   |

  Escenario: Un cliente inexistente muestra el bloqueo
    Dado que abro la ruta "/#/noexiste/login"
    Entonces veo el texto "Cliente no encontrado"
    Y ya no veo el texto "Acceso suspendido"
    Cuando pulso el botón "Ir al acceso de plataforma"
    Entonces sigo en el formulario de acceso
