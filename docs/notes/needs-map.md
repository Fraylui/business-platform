# Mapa de necesidades por negocio

Fecha: 2026-11-20. Principio del dueño del proyecto: **el sistema cubre las necesidades internas de cada negocio según lo que necesite.** Cada necesidad es una función que se enciende por negocio y, si corresponde, se cobra aparte.

Hoy hay 25 rubros. Cada uno enciende de entrada sus funciones, que el dueño puede cambiar después; el rubro es solo la plantilla de arranque. Este mapa dice qué necesita cada familia de negocios, qué ya cubrimos y qué falta.

## Lo que todo negocio necesita

| Necesidad | Estado |
|---|---|
| Vender rápido, ticket, Yape y Plin, sin internet | Hecho |
| Stock por movimientos, poco stock, avisos | Hecho |
| Caja (cuatro modos), gastos, cuadre | Hecho |
| Clientes y fiado | Hecho (función activable) |
| Compras, proveedores y deudas | Hecho |
| Devoluciones, anulaciones y separados | Hecho |
| Reportes con gráficos y Excel | Hecho |
| Equipo, roles, permisos y límites | Hecho |
| Toma de inventario guiada y diferencias | Hecho (Loop 13) |
| Mermas por motivo, producto y persona | Hecho (Loop 13, en Reportes) |
| Margen por producto y precio sugerido cuando sube el costo | Hecho (al comprar desde el Loop 7; revisión en Productos › Márgenes, Loop 13) |
| Lista de reposición para el proveedor | Hecho (Loop 13, en Compras) |
| Boleta y factura electrónica SUNAT | **Falta** (extra pagado, con un proveedor autorizado) |
| Exportar todos sus datos | Hecho (Loop 13, en Ajustes) |

## Por familia de negocio

| Familia (rubros) | Necesidades internas propias | Cubierto | Falta |
|---|---|---|---|
| **Abarrotes** (bodega, minimarket, mascotas) | Vencimientos, venta por peso y por presentación, combos, fiado | Todo | Reposición sugerida y mermas (comunes) |
| **Mayoristas** (distribuidora, materiales, ferretería) | Precios por volumen y por tipo de cliente, cotizaciones, reparto y cobranza en ruta, crédito a empresas | Presentaciones, peso, fiado | **Listas de precios por cliente o volumen**, **cotizaciones**, **reparto con cobranza** |
| **Salud** (botica) | Recetas, controlados bloqueados, vencimientos por lote | Todo | Alternativos ya hechos; libro de controlados para inspección |
| **Moda / boutiques** (ropa, zapatillas, calzado, lencería, joyas) | Cuadrícula de talla y color, etiquetas, fotos, venta por WhatsApp e Instagram, compra por serie, cambios de talla, temporadas, clientas frecuentes | Variantes simples, devoluciones y cambios, separados | **Cuadrícula talla × color**, **etiquetas**, **fotos y catálogo para compartir**, compra por curva, temporadas, fidelización (detalle en `boutique-research.md`) |
| **Tecnología** (celulares, cómputo, electrodomésticos) | IMEI y series, garantía, reparaciones | Series, garantía, órdenes de trabajo | Cotizaciones |
| **Vehículos** (repuestos de autos y motos, taller) | Compatibilidad, órdenes de trabajo, comisiones de mecánicos | Todo | **Citas** del taller |
| **Servicios** (barbería, salón y spa, lavandería) | Servicios con comisión, combos, **citas**, fecha de entrega (lavandería) | Servicios, comisiones, combos, órdenes | **Citas y agenda** por profesional |
| **Comercio variado** (bazar, librería, juguetería, deportes, muebles) | Productos varios, variantes, garantía, temporadas escolares | Todo | Nada propio |
| **Comida** (restaurante, pollería, cafetería, juguería): **sin rubro todavía** | Mesas, comandas a cocina, recetas que descuentan insumos, costo por plato, delivery | Venta y caja | **Todo el módulo de comida** |
| **Varias sucursales** (cualquier rubro) | Traspasos entre sucursales y almacenes | Stock y caja por sucursal | **Traspasos** |

## Cómo se adapta cada negocio

1. **Al registrarse:** el rubro enciende sus funciones. Lo mejor es preguntar "¿qué haces en tu negocio?" y encender por respuesta, porque en el Perú los negocios son mixtos.
2. **Después:** en Ajustes, una sola pantalla de **Funciones del negocio** muestra cada necesidad con lo que resuelve, si está incluida o es un extra, y un interruptor.
3. **Para lo que es único de un negocio:** campos propios y reglas automáticas (base de plataforma), sin programar.
4. **Más adelante:** el dueño lo describe con sus palabras y el sistema propone qué encender.

## Orden sugerido de lo que falta

Por cuántos negocios lo necesitan y cuánto les ahorra o cuánto se puede cobrar:

1. **Perder menos plata** (todos): toma de inventario, mermas, margen y precio sugerido, reposición, exportar todo.
2. **Facturación electrónica** (todo negocio formal; extra pagado).
3. **Citas y agenda** (barberías, salones, spas, talleres).
4. **Mayoristas:** listas de precios, cotizaciones y reparto con cobranza.
5. **Comida:** mesas, comandas y recetas.
6. **Traspasos entre sucursales** y **fidelización**.

Cada uno nace como función activable, con sus permisos, su configuración y su prueba en navegador, como las anteriores.
