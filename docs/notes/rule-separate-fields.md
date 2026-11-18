En [[project-darrev]] cada dato se guarda en su propia variable/columna: nombres y apellidos por separado, y lo mismo con todo dato compuesto (documento = tipo + número; teléfono; dirección = departamento, provincia, distrito, vía, número, referencia; monto + moneda; fecha y hora).

**Why:** pedido expreso del usuario el 2026-11-15 ("nombres, apellidos, cada variable por separado"). Permite buscar, ordenar, validar, cruzar con DNI/RUC y exportar sin partir textos.

**How to apply:** nunca un campo "nombre completo" como dato guardado; el nombre completo se arma al mostrar. Propuesta pendiente de confirmar con el usuario: en personas usar nombres, apellido paterno y apellido materno (como el DNI peruano); en empresas, razón social y nombre comercial separados. Nombres técnicos en inglés (`firstNames`, `paternalSurname`, `maternalSurname`), etiquetas en español. Respetar también [[feedback-darrev-sin-marca]] y [[feedback-darrev-workflow]].
