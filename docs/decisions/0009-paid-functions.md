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
| **Rubro adicional** | Las funciones de otro tipo de negocio que quiera sumar a su plan | Pago mensual según el rubro |
| **Extras** | Un módulo o función que su plan no trae | Pago por cada uno |

Reglas:

1. El cliente ve cada cosa con su precio y el total antes de pagar.
2. Los planes son configurables desde el panel interno, sin programar: nombres, cantidad de planes, módulos, límites, precios, extras, pruebas y promociones.
3. Cada función tiene un código propio. El servidor revisa si el negocio la tiene contratada y nunca decide por el nombre del plan.
4. Acceso efectivo = lo contratado + permiso del rol + alcance + límite.
5. El rubro solo propone el paquete inicial. Cualquier negocio puede contratar cualquier función.
6. Nunca se hace una versión del sistema para un solo cliente.
7. Si un extra deja de pagarse, sus datos se conservan y se pueden ver y exportar, pero no se registran datos nuevos con esa función.
8. Las reglas de integridad, seguridad e historial nunca son un extra.

## Cómo se desarrolla todo lo que se vende

Todo lo que se vende es un elemento del catálogo comercial, con estos datos:

| Dato | Ejemplo |
|---|---|
| **Código** | `WORK_ORDERS` |
| **Tipo** | Función, módulo, rubro, capacidad, servicio o consumo |
| **Forma de cobro** | Mensual, pago único o por uso |
| **Costo para nosotros** | Soporte, proveedor o servidor |
| **Precio** | Por plan, rubro o cliente |
| **Límite** | 5 usuarios o 500 comprobantes al mes |
| **Requisitos** | Comisiones requiere servicios |

| Tipo | Ejemplos | Cobro |
|---|---|---|
| **Función** | IMEI, tallas, lotes | Incluida en el plan o mensual |
| **Módulo** | Fiado, órdenes de trabajo, agenda | Incluido en el plan o mensual |
| **Rubro adicional** | Sumar celulares a una bodega | Mensual |
| **Capacidad** | Usuario, sucursal, caja o almacén | Mensual por unidad |
| **Servicio** | Carga de productos, capacitación, instalación | Pago único |
| **Consumo** | Comprobantes electrónicos, mensajes automáticos | Por paquete o por uso |

Pasos para cada necesidad nueva:

1. Confirmar que sirve a varios negocios y cuánto pagarían.
2. Clasificarla en el catálogo, con su costo, precio y margen.
3. Construirla detrás de su código, con control en el servidor y en la pantalla.
4. Probar el negocio que la tiene contratada y el que no.
5. Medir su uso, su soporte y su ganancia.

Nada se construye sin saber quién lo pagará y cuánto deja. Un desarrollo para un solo cliente se cotiza aparte, y solo entra al sistema si también sirve a otros negocios.

## Ejemplo

Una bodega en el plan más bajo vende por unidad, kilo o pack y controla vencimientos. Si necesita fiado, sube de plan o lo agrega como extra. Si empieza a vender celulares, agrega IMEI y garantía. Si contrata otro trabajador, paga un usuario adicional.

## Planes iniciales

Estos tres planes son el punto de partida aprobado y se pueden cambiar desde el panel interno.

| Qué se puede configurar | Ejemplo |
|---|---|
| **Familias de negocio** | Crear una familia, cambiar sus rubros o darle planes propios |
| **Planes** | Crear, renombrar, ocultar o retirar un plan |
| **Rubros adicionales** | Precio de cada rubro y qué funciones suma |
| **Formas de pago** | Mensual, anual u otro período, con su descuento |
| **Extras** | Crear un extra, cambiar su precio o definir en qué planes se ofrece |
| **Por tipo de negocio** | El plan Inicial de una botica trae lotes y el de una tienda de ropa trae tallas |
| **Módulos** | Mover fiado del plan Negocio al plan Inicial |
| **Límites** | Cantidad de usuarios, sucursales, cajas y almacenes |
| **Precios** | Mensual, anual, promociones y precio de cada extra |
| **Prueba gratis** | Duración por plan o por cliente |
| **Condición especial** | Agregar un módulo o un límite a un cliente puntual |
| **Costos y márgenes** | Registrar cuánto cuesta cada elemento y ver cuánto deja |
| **Metas** | Margen mínimo, clientes esperados y alertas cuando algo deja pérdida |

Un cambio de plan no altera lo que ya contrató un cliente hasta su renovación, salvo que se le aplique expresamente. Cada cambio guarda quién lo hizo y cuándo.

Falta definir los límites y los precios iniciales.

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

- Hoy el dueño puede activar funciones sin pagar y el registro suma gratis todos los rubros que marque. Eso cambia cuando se construyan las suscripciones en el Loop 13: un rubro será el principal y los demás serán adicionales.
- Las funciones nuevas deben construirse de modo que se puedan activar o desactivar por negocio.
- Reemplaza la propuesta anterior de no tener planes por niveles.
