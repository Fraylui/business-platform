# Loop 12: arranque rápido

## Objetivo

Que un negocio nuevo cobre su primera venta en menos de 15 minutos, sin ayuda. Debe cargar sus productos de una vez desde Excel y saber qué le falta configurar.

Versión al cerrar este loop: `v0.12.0`.

La investigación está en `docs/notes/quick-start-research.md`.

## Propuesta (2026-11-20)

El usuario aceptó la recomendación de hacer este loop antes del panel interno. Se construye así salvo que indique otra cosa.

## Cómo se debe sentir

- El dueño entra y ve qué le falta, en pocas palabras y en orden. Cada paso lleva directo a donde se hace.
- Cargar 300 productos desde Excel es tan simple como descargar la plantilla, llenarla y subirla. Antes de guardar se ve qué entra, qué está repetido y qué tiene error.
- Nada se guarda a medias: o entra el archivo bueno, o no entra nada.

## Lista para empezar (en Inicio)

| Paso | Se marca cuando | Lleva a |
|---|---|---|
| **Tus productos** | Hay al menos un producto con stock | Productos (uno por uno o desde Excel) |
| **Tu primera venta** | Hay al menos una venta | Mostrador |
| **Cómo manejas el dinero** | El dueño eligió el modo de caja | Caja |
| **Tu equipo** | Hay al menos un trabajador, o el dueño marcó "Trabajo solo" | Equipo |
| **Avisos en este celular** | Este equipo tiene los avisos activados | Avisos (en iPhone, primero agregarlo a la pantalla de inicio) |

Se oculta sola al completar los cinco pasos, y el dueño también puede ocultarla antes.

## Importar productos

| Tema | Regla |
|---|---|
| **Plantilla** | CSV con encabezados en español: Nombre, Marca, Línea, Unidad, Precio, Código de barras, Stock inicial, Costo unitario, Stock mínimo. Abre en Excel |
| **Formato** | Separador coma o punto y coma; decimales con punto o coma; UTF-8 con o sin BOM |
| **Obligatorio** | Nombre y precio. Unidad por defecto: unidad |
| **Repetidos** | Mismo nombre y marca que un producto existente, mismo código de barras, o repetido dentro del archivo |
| **Vista previa** | Cada fila: nueva, repetida (no se importa) o con error (dice cuál). Solo se confirma si no hay errores |
| **Guardar** | Todo o nada, una sola vez aunque se reintente. El stock inicial entra como apertura con su costo |
| **Límites** | Hasta 2 000 filas y 1 MB por archivo |
| **Permiso** | Quien administra productos |

## Entregas

| # | Entrega | Contenido |
|---|---|---|
| 1 | Importación en el servidor | Lectura del CSV, vista previa, guardado en una transacción, pruebas |
| 2 | Pantalla de importación | Descargar plantilla, subir, vista previa, confirmar |
| 3 | Avance del negocio en el servidor | Pasos cumplidos, "Trabajo solo" y ocultar la lista |
| 4 | Lista en Inicio | Cinco pasos con su enlace; avisos e iPhone desde el equipo |
| 5 | Cierre | Recorrido, `quality.cmd`, revisión de código y de seguridad |

## Fuera de este loop

- Leer archivos `.xlsx` directamente (se guarda como CSV desde Excel).
- Catálogo inicial por rubro y carga asistida por una persona (extras pagados).
- Importar clientes y proveedores.

## Estado al 2026-11-20

- Hecho: importación desde Excel (lector, vista previa, importación de todo o nada, pantalla en Productos), la lista "Para empezar" en Inicio y la entrada al inicio tras registrarse.
- Revisión de código hecha y corregida: números muy grandes, permiso de stock en la vista previa, sucursal principal, códigos de barras que Excel cambia, miles o decimales ambiguos, celdas con salto de línea y cambios simultáneos de la lista.
- Revisión de seguridad: permisos, límites de tamaño, transacción única y exportación que neutraliza fórmulas.
- Recorrido `quick-start-journey.mjs`: 7 comprobaciones.
