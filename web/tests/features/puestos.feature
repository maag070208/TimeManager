# language: es
Característica: Departamentos y puestos
  Para no confundir puesto de trabajo con puesto de nómina
  como administrador del cliente
  quiero un solo catálogo de puestos, con salario opcional, que se elige en la ficha de cada persona

  Antecedentes:
    Dado que inicié sesión en "acme" como "acme.admin"
    Y abro el catálogo de puestos

  Escenario: Un puesto se da de alta solo con su nombre
    Cuando pulso el botón "Agregar"
    Entonces ya no se pide un puesto de trabajo aparte
    Cuando escribo el nombre "Repartidor"
    Y pulso el botón "Guardar"
    Entonces veo el puesto con el salario "Sin salario"

  Escenario: El salario es opcional, pero si se escribe debe ser mayor a 0
    Cuando pulso el botón "Agregar"
    Y escribo el nombre "Hornero"
    Entonces el botón "Guardar" está habilitado
    Cuando escribo el salario diario "0"
    Entonces el botón "Guardar" está deshabilitado
    Cuando escribo el salario diario "350"
    Y pulso el botón "Guardar"
    Entonces veo el puesto con el salario "$350.00"

  Escenario: El puesto de una persona se elige en su expediente y queda en el catálogo
    Dado una persona del cliente
    Cuando abro la edición de su expediente
    Y le escribo el puesto nuevo "Panadero"
    Y guardo su expediente
    Y abro el catálogo de puestos
    Entonces veo el puesto con el salario "Sin salario"
    Y el puesto tiene 1 persona
    Y tomo una captura "puesto-desde-expediente"
