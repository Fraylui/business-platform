# 0009. Cada negocio paga por lo que usa

**Estado:** aceptada · 2026-11-18

## Contexto

La plataforma resuelve necesidades distintas con un solo sistema. Cada negocio elige un plan, y ese plan trae lo que sirve a su tipo de negocio. El plan más bajo incluye solo algunos módulos y los planes superiores agregan más. Lo que quiera sumar después tiene un costo adicional.

## Decisión

Lo contratado se decide con dos preguntas: **qué necesita este tipo de negocio** y **qué nivel de plan eligió**.

| Parte | Qué incluye | Cómo se cobra |
|---|---|---|
| **Núcleo** | Lo que todo negocio necesita para vender con orden | Incluido en todos los planes |
| **Funciones de su negocio** | Lo indispensable para vender lo que ofrece, como presentaciones en una botica o tallas en una tienda de ropa | Incluidas desde el plan más bajo |
| **Módulos del plan** | Herramientas de gestión que aumentan con cada nivel | Precio del plan |
| **Capacidad adicional** | Más usuarios, sucursales, cajas o almacenes | Pago por cada unidad |
| **Extras** | Un módulo o función que su plan no trae | Pago por cada uno |

Reglas:

1. El cliente ve cada cosa con su precio y el total antes de pagar.
2. Ningún precio se escribe en el código. Paquetes, extras, pruebas y promociones se administran desde el panel interno.
3. Cada función tiene un código propio, y el servidor revisa si el negocio la contrató.
4. Acceso efectivo = lo contratado + permiso del rol + alcance + límite.
5. El rubro solo propone el paquete inicial. Cualquier negocio puede contratar cualquier función.
6. Nunca se hace una versión del sistema para un solo cliente.
7. Si un extra deja de pagarse, sus datos se conservan y se pueden ver y exportar, pero no se registran datos nuevos con esa función.
8. Las reglas de integridad, seguridad e historial nunca son un extra.

## Ejemplo

Una bodega en el plan más bajo vende por unidad, kilo o pack y controla vencimientos. Si necesita fiado, sube de plan o lo agrega como extra. Si empieza a vender celulares, agrega IMEI y garantía. Si contrata otro trabajador, paga un usuario adicional.

## Propuesta inicial de planes

Falta confirmar los nombres, el contenido de cada nivel, los límites y los precios.

| Plan | Qué agrega |
|---|---|
| **Inicial** | Núcleo, funciones de su negocio, control simple de ingresos y efectivo, ticket y resumen del día |
| **Negocio** | Caja compartida o por turnos, fiado, compras, alertas y reportes del negocio |
| **Avanzado** | Varias cajas y sucursales, módulos especiales de su rubro y reportes avanzados |

| Tipo de negocio | Módulos especiales en el plan Avanzado |
|---|---|
| **Taller** | Órdenes de trabajo y comisiones |
| **Barbería o spa** | Agenda y comisiones |
| **Ferretería o mayorista** | Proformas y listas de precios |
| **Celulares** | Órdenes de reparación |

La facturación electrónica es un extra disponible en cualquier plan.

## Consecuencias

- Hoy el dueño puede activar funciones sin pagar. Eso cambia cuando se construyan las suscripciones en el Loop 13.
- Las funciones nuevas deben construirse de modo que se puedan activar o desactivar por negocio.
- Reemplaza la propuesta anterior de no tener planes por niveles.
