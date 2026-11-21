# Loop 15: base de plataforma

## Objetivo

Pasar de un sistema de gestión (nivel 1) a una plataforma: que el negocio **conecte, adapte, automatice e integre** sin programar y sin que una actualización rompa nada. Es la base de los niveles 2 a 5 de la visión.

Pedido por el dueño el 2026-11-20 ("moderniza todo"; "no un simple sistema web"). El estudio que lo sustenta está en `docs/notes/platform-benchmark.md`.

Versión al cerrar este loop: `v0.13.0`. El panel interno pasa a ser el Loop 14, y la producción segura el 15.

## Las cuatro piezas

| # | Pieza | Qué resuelve | Referente que superamos |
|---|---|---|---|
| 1 | **Eventos del negocio** | Todo lo importante (venta, devolución, stock bajo, caja cerrada, fiado vencido…) queda como un evento confiable, guardado en la misma transacción (bandeja de salida) y procesado una sola vez | ServiceNow, eventos de Salesforce |
| 2 | **Reglas automáticas** | "Cuando pase esto, si se cumple aquello, haz esto otro", armadas por el dueño con plantillas por rubro, con historial legible de cada ejecución | Shopify Flow, Salesforce Flow |
| 3 | **Campos propios** | Cada negocio agrega datos a productos y clientes (texto, número, fecha, lista, sí o no) que aparecen en formularios, tablas, filtros e importación | Objetos y campos de Salesforce, Odoo Studio |
| 4 | **API pública y webhooks** | Llaves por negocio con permisos acotados y webhooks firmados con reintentos, para conectar contabilidad, tienda en línea o lo que el negocio use | Shopify, Stripe |

Además, en el frontend:

- **Tiempo real:** las pantallas se actualizan solas cuando ocurre un evento, por ejemplo una venta en otra caja o un aviso nuevo, sin recargar.
- **Configuración en un solo lugar:** Ajustes reúne funciones, campos propios, reglas, conexiones y apariencia.

## Reglas de diseño

- **Seguro por defecto:** una regla no puede borrar ni mover dinero. Sus acciones son avisar, crear una tarea pendiente, etiquetar o llamar a un webhook. Tiene tope de ejecuciones y se apaga sola si falla repetidamente.
- **Nunca se rompe al actualizar:** campos y reglas se guardan como configuración versionada y validada por el sistema, nunca como código del cliente.
- **Explicable:** cada ejecución dice qué evento la disparó, qué condición se cumplió y qué hizo.
- **Aislado:** eventos, reglas, campos y llaves viven en la base de cada negocio.
- **Medible:** tiempo de procesamiento de eventos, fallas de webhooks y ejecuciones por regla quedan visibles.

## Entregas

| # | Entrega | Contenido |
|---|---|---|
| 1 | Eventos | Tabla de eventos en la misma transacción, procesador con reintentos, primeros eventos (venta, devolución, stock bajo, caja) |
| 2 | Reglas | Modelo, motor, plantillas por rubro, historial, pantalla para armarlas en lenguaje simple |
| 3 | Campos propios | Definición por negocio, validación en el servidor, formularios, tablas, filtros e importación |
| 4 | API y webhooks | Llaves con alcance, webhooks firmados (HMAC) con reintentos, documentación pública |
| 5 | Tiempo real | Canal de eventos al navegador (SSE) para ventas, avisos y caja |
| 6 | Cierre | Pruebas, recorridos, `quality.cmd`, revisión de código y de seguridad |

## Fuera de este loop

- Configurar el negocio con palabras usando inteligencia artificial. Necesita las piezas 2 y 3 primero; va en el loop siguiente a esta base.
- Tienda de aplicaciones de terceros.
- Predicciones (reposición, demanda).

## Antes de empezar

Cerrar el Loop 12 (arranque rápido): faltan sus recorridos, las revisiones y `quality.cmd`.
