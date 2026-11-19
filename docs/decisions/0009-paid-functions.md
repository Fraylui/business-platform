# 0009. Cada negocio paga por lo que usa

**Estado:** aceptada · 2026-11-18

## Contexto

La plataforma resuelve necesidades distintas con un solo sistema. Cada negocio recibe un paquete según lo que vende, y lo que quiera agregar después tiene un costo adicional.

## Decisión

| Parte | Qué incluye | Cómo se cobra |
|---|---|---|
| **Núcleo** | Lo que todo negocio necesita para vender con orden | Incluido en todo paquete |
| **Paquete del negocio** | Las funciones que ese tipo de negocio necesita | Precio del paquete |
| **Capacidad adicional** | Más usuarios, sucursales, cajas o almacenes | Pago por cada unidad |
| **Funciones extra** | Algo que su paquete no trae | Pago por cada función |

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

Una bodega paga su paquete con presentaciones, peso y vencimientos. Si empieza a vender celulares, agrega IMEI y garantía. Si contrata otro trabajador, paga un usuario adicional.

## Propuesta inicial de clasificación

Falta confirmar qué entra en cada paquete y definir los precios.

| Grupo | Funciones |
|---|---|
| **Núcleo** | Venta, cobro, productos, stock, ticket, control simple de ingresos, roles e historial |
| **Funciones de producto** | Presentaciones, peso o medida, variantes, vencimientos, series e IMEI, garantía, compatibilidad, receta y servicios |
| **Módulos extra** | Caja con turnos, fiado, comisiones, órdenes de trabajo, proformas, agenda, reportes avanzados y facturación electrónica |
| **Capacidad** | Usuarios, sucursales, cajas y almacenes |

## Consecuencias

- Hoy el dueño puede activar funciones sin pagar. Eso cambia cuando se construyan las suscripciones en el Loop 13.
- Las funciones nuevas deben construirse de modo que se puedan activar o desactivar por negocio.
- Reemplaza la propuesta anterior de incluir todas las características de producto en el paquete base.
