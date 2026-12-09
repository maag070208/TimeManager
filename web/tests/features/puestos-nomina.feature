# language: es
Característica: Catálogo de puestos de nómina
  Para armar la pre-nómina
  como administrador del cliente
  quiero dar de alta puestos aunque todavía no exista ningún cargo

  Antecedentes:
    Dado que inicié sesión en "acme" como "acme.admin"
    Y abro el catálogo de puestos de nómina

  Escenario: Un cargo nuevo se puede escribir aunque no haya ninguno
    Cuando pulso el botón "Agregar"
    Y escribo el nombre "Repartidor"
    Y escribo el cargo "Chofer repartidor"
    Entonces se ofrece usar el cargo "Chofer repartidor"
    Cuando elijo usar el cargo "Chofer repartidor"
    Y escribo el salario diario "350"
    Y pulso el botón "Guardar"
    Entonces veo el puesto con el cargo "Chofer repartidor"

  Escenario: El cargo es opcional
    Cuando pulso el botón "Agregar"
    Y escribo el nombre "Auxiliar sin cargo"
    Y escribo el salario diario "300"
    Y pulso el botón "Guardar"
    Entonces veo el puesto en el catálogo

  Escenario: Sin salario diario no se puede guardar
    Cuando pulso el botón "Agregar"
    Y escribo el nombre "Sin salario"
    Entonces el botón "Guardar" está deshabilitado
    Cuando escribo el salario diario "0"
    Entonces el botón "Guardar" está deshabilitado
    Cuando escribo el salario diario "280"
    Entonces el botón "Guardar" está habilitado

  Escenario: Un cargo ya usado aparece como sugerencia
    Dado que agregué un puesto con el cargo "Hornero"
    Cuando pulso el botón "Agregar"
    Y escribo el cargo "Horn"
    Entonces se sugiere el cargo "Hornero"
