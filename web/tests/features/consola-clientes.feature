# language: es
Característica: Consola de clientes de la plataforma
  Para dar de alta y operar a cada empresa
  como equipo de CheckLab
  quiero ver, crear, configurar y suspender clientes desde la consola

  Antecedentes:
    Dado que entré a la consola de plataforma

  Regla: La lista de clientes

    Escenario: El cliente más reciente aparece primero
      Dado que doy de alta un cliente nuevo
      Cuando abro la lista de clientes
      Entonces el primer cliente de la lista es el que acabo de dar de alta
      Y los clientes están ordenados del más nuevo al más viejo

    Escenario: Buscar por nombre deja solo a ese cliente
      Cuando abro la lista de clientes
      Y busco el cliente "Beta"
      Entonces veo al cliente "Cliente E2E Beta" en la lista
      Y no veo al cliente "Cliente E2E Acme" en la lista

    Escenario: Buscar por subdominio también encuentra al cliente
      Cuando abro la lista de clientes
      Y busco el cliente "acme"
      Entonces veo al cliente "Cliente E2E Acme" en la lista
      Y no veo al cliente "Cliente E2E Beta" en la lista

    Escenario: Una búsqueda sin coincidencias no muestra clientes
      Cuando abro la lista de clientes
      Y busco el cliente "no-existe-zzz"
      Entonces no veo al cliente "Cliente E2E Acme" en la lista
      Y no veo al cliente "Cliente E2E Beta" en la lista

  Regla: El alta de un cliente

    Escenario: El alta entrega el usuario y la contraseña provisional
      Cuando doy de alta un cliente nuevo
      Entonces veo el texto "está listo"
      Y veo el usuario del administrador del cliente
      Y veo el texto "Contraseña inicial"

    Escenario: El subdominio se propone a partir del nombre
      Cuando abro el formulario de nuevo cliente
      Y escribo el nombre de empresa "Panadería La Espiga"
      Entonces el subdominio propuesto es "panaderia-la-espiga"

    Escenario: No se puede crear un cliente sin datos
      Cuando abro el formulario de nuevo cliente
      Y pulso el botón "Crear cliente"
      Entonces sigo en el formulario de nuevo cliente

    Escenario: No se puede repetir el subdominio de otro cliente
      Cuando abro el formulario de nuevo cliente
      Y lleno el alta con el subdominio "acme"
      Y pulso el botón "Crear cliente"
      Entonces sigo en el formulario de nuevo cliente

  Regla: Suspender y reactivar

    Escenario: Suspender pide confirmación y bloquea la entrada como soporte
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Cuando pulso el botón "Suspender"
      Entonces veo el texto "¿Suspender a"
      Cuando confirmo con "Suspender"
      Entonces la ficha dice que el cliente está "Suspendido"
      Y el botón "Entrar como soporte" está deshabilitado

    Escenario: Cancelar la suspensión deja al cliente activo
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Cuando pulso el botón "Suspender"
      Y confirmo con "Cancelar"
      Entonces la ficha dice que el cliente está "Activo"

    Escenario: Reactivar devuelve el acceso
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Y suspendo al cliente
      Cuando pulso el botón "Reactivar"
      Y confirmo con "Reactivar"
      Entonces la ficha dice que el cliente está "Activo"
      Y el botón "Entrar como soporte" está habilitado

    Escenario: El personal de un cliente suspendido ve el aviso de suspensión
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Y suspendo al cliente
      Cuando su administrador abre el acceso de su empresa
      Entonces veo el texto "Acceso suspendido"
      Y veo el texto "El acceso de esta empresa está suspendido"
      Y ya no veo el texto "Cliente no encontrado"
      Y no aparece el formulario de acceso
      Y tomo una captura "cliente-suspendido"

    Escenario: Al reactivar, su personal vuelve a ver el formulario de acceso
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Y suspendo al cliente
      Cuando pulso el botón "Reactivar"
      Y confirmo con "Reactivar"
      Y su administrador abre el acceso de su empresa
      Entonces sigo en el formulario de acceso
      Y ya no veo el texto "Acceso suspendido"

  Regla: Operar como soporte

    Escenario: Entrar como soporte abre el inicio del cliente
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Cuando pulso el botón "Entrar como soporte"
      Entonces veo el nombre del cliente en la barra superior

  Regla: Módulos del cliente

    Escenario: Apagar un módulo persiste y se puede reactivar
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Y abro la pestaña de módulos
      Cuando apago el interruptor "Teletrabajo NOM-037"
      Entonces veo el texto "ya no ven Teletrabajo NOM-037"
      Cuando recargo la página
      Y abro la pestaña de módulos
      Entonces veo el texto "ya no ven Teletrabajo NOM-037"
      Cuando enciendo el interruptor "Teletrabajo NOM-037"
      Entonces ya no veo el texto "ya no ven Teletrabajo NOM-037"

    Escenario: Apagar Asistencia avisa en los módulos que dependen de ella
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Y abro la pestaña de módulos
      Cuando apago el interruptor "Asistencia y relojes"
      Entonces veo el texto "requiere que Asistencia esté activo"

  Regla: Canales de checada

    Escenario: Apagar y volver a encender un canal
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Y abro la pestaña de módulos
      Y el canal "App móvil" está encendido
      Cuando apago el interruptor "App móvil"
      Entonces veo el texto "Canal App móvil apagado."
      Y el interruptor "App móvil" está apagado
      Cuando enciendo el interruptor "App móvil"
      Entonces el interruptor "App móvil" está encendido

    Escenario: El último canal activo no se puede apagar
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Y abro la pestaña de módulos
      Cuando dejo solo el canal "Web" encendido
      Entonces el interruptor "Web" está encendido
      Y el interruptor "Web" no se deja apagar
      Y veo el texto "No puedes apagar el último canal activo."

  Regla: Plan y cobros

    Escenario: Asignar un plan lo muestra en la cuenta
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Cuando asigno el plan "Esencial"
      Entonces la cuenta muestra el plan "Esencial"

    Escenario: Registrar un cargo y marcarlo pagado
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Cuando registro un cargo de 1500 pesos
      Entonces el cargo aparece en el kardex como "Pendiente"
      Cuando marco el cargo como pagado
      Entonces el cargo aparece en el kardex como "Pagado"

    Escenario: Un cargo sin monto no se registra
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Cuando intento registrar un cargo sin monto
      Entonces el diálogo de cargo sigue abierto

  Regla: Edición y bitácora

    Escenario: Cambiar el nombre del cliente
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Cuando cambio el nombre del cliente a "Cliente Renombrado"
      Entonces el título de la ficha es "Cliente Renombrado"

    Escenario: La actividad registra el alta del cliente
      Dado que doy de alta un cliente nuevo
      Y abro la ficha del cliente
      Cuando pulso la pestaña "Actividad"
      Entonces veo el texto "Cliente creado"
